import type { Sql } from 'postgres';
import { hasRole } from './roles';

/** The team documentation. It lives in the database, so that it can be read while the Minecraft server is down. */

export type DocsUser = { playerId: string; playerName: string; role: string };
type Page = { slug: string; parent: string; title: string; body: string; position: number; topics: string[]; version: number; updated_at: Date; updated_by: string; deleted: boolean };
type Component = { id: string; label?: string; description?: string; shortExample?: string; longExample?: string[]; params?: Array<{ name: string; description?: string; default?: unknown; defaultValue?: unknown; required?: boolean }> };
type Catalog = Record<string, unknown>;
type Options = {
  db: Sql;
  authenticate: (request: Request) => Promise<DocsUser | null>;
  /** Asks the Minecraft server for its components, or returns null if it does not answer. */
  loadCatalog: (request: Request) => Promise<Catalog | null>;
};

export const REFERENCES = [
  { id: 'actions', single: 'action', title: 'Actions' },
  { id: 'conditions', single: 'condition', title: 'Conditions' },
  { id: 'objectives', single: 'objective', title: 'Objectives' }
] as const;
/** Pages that everybody can read without an account, for people who want to join the team. */
const PUBLIC_PAGES = new Set(['grundlagen']);
/** What the team adds to a generated entry is a page of its own that no list shows. */
const NOTE = /^ref-(action|condition|objective)-[a-z0-9_-]+$/;
const SLUG = /^[a-z0-9][a-z0-9_-]{0,119}$/;
const IMAGE_TYPES: Record<string, (bytes: Uint8Array) => boolean> = {
  'image/png': (bytes) => bytes[0] === 0x89 && bytes[1] === 0x50,
  'image/jpeg': (bytes) => bytes[0] === 0xff && bytes[1] === 0xd8,
  'image/gif': (bytes) => bytes[0] === 0x47 && bytes[1] === 0x49,
  'image/webp': (bytes) => bytes[0] === 0x52 && bytes[8] === 0x57
};
const MAX_IMAGE = 8 * 1024 * 1024;
const MAX_FILE = 2 * 1024 ** 3;
/** Files arrive in pieces, so that no proxy or slow connection ends a large upload. The editor uses the same size. */
const MAX_PART = 4 * 1024 * 1024;
const FILE_ID = /^[0-9a-f]{32}$/;
const MAX_BODY = 1024 * 1024;

export function createDocs({ db, authenticate, loadCatalog }: Options) {
  let ready: Promise<unknown> | undefined;
  const prepare = () => ready ??= createTables(db).catch((error) => { ready = undefined; throw error; });
  const pages = async () => {
    const rows = await db<Page[]>`SELECT slug, parent, title, body, position, topics, version, updated_at, updated_by, deleted FROM hermes_docs.pages ORDER BY position, lower(title)`;
    return [...rows];
  };
  const page = async (slug: string) => (await db<Page[]>`SELECT * FROM hermes_docs.pages WHERE slug = ${slug}`)[0];
  const storedCatalog = async () => (await db`SELECT data, updated_at FROM hermes_docs.catalog WHERE id = 1`)[0] as { data: Catalog; updated_at: Date } | undefined;

  async function save(slug: string, body: Record<string, unknown>, user: DocsUser) {
    const title = String(body.title ?? '').trim().slice(0, 200);
    const text = String(body.body ?? '').replaceAll('\r\n', '\n').trimEnd();
    if (!title) return fail('The page needs a title.');
    if (text.length > MAX_BODY) return fail('The page is too long.');
    const parent = String(body.parent ?? '');
    const topics = Array.isArray(body.topics) ? [...new Set(body.topics.map(String))].slice(0, 100) : [];
    const version = Number(body.version) || 0;
    return await db.begin(async (sql) => {
      const all = await sql<Page[]>`SELECT slug, parent, version, deleted FROM hermes_docs.pages FOR UPDATE`;
      const existing = all.find((entry) => entry.slug === slug);
      if ((existing?.version ?? 0) !== version) {
        const [current] = await sql<Page[]>`SELECT * FROM hermes_docs.pages WHERE slug = ${slug}`;
        return answer({ error: 'Somebody else saved this page in the meantime.', page: current && pageDto(current) }, 409);
      }
      if (parent && (!all.some((entry) => entry.slug === parent && !entry.deleted) || NOTE.test(slug) || isInside(all, parent, slug))) return fail('The page cannot be placed there.');
      const [saved] = await sql<Page[]>`
        INSERT INTO hermes_docs.pages (slug, parent, title, body, position, topics, version, updated_by)
        VALUES (${slug}, ${parent}, ${title}, ${text}, (SELECT coalesce(max(position), 0) + 1 FROM hermes_docs.pages WHERE parent = ${parent}), ${topics}, 1, ${user.playerName})
        ON CONFLICT (slug) DO UPDATE SET parent = excluded.parent, title = excluded.title, body = excluded.body, topics = excluded.topics, deleted = false,
          position = CASE WHEN pages.parent = excluded.parent THEN pages.position ELSE excluded.position END,
          version = pages.version + 1, updated_at = now(), updated_by = excluded.updated_by
        RETURNING *`;
      await sql`INSERT INTO hermes_docs.versions (slug, version, title, body, author) VALUES (${slug}, ${saved.version}, ${title}, ${text}, ${user.playerName})`;
      return answer(pageDto(saved));
    });
  }

  async function order(body: Record<string, unknown>) {
    const slugs = Array.isArray(body.slugs) ? body.slugs.map(String) : [];
    await db.begin(async (sql) => {
      for (const [index, slug] of slugs.entries()) await sql`UPDATE hermes_docs.pages SET position = ${index + 1} WHERE slug = ${slug} AND parent = ${String(body.parent ?? '')}`;
    });
    return answer({ success: true });
  }

  /** Pages below a deleted one move up to where it was. */
  async function remove(slug: string, user: DocsUser) {
    const existing = await page(slug);
    if (!existing || existing.deleted) return fail('This page does not exist.', 404);
    await db.begin(async (sql) => {
      await sql`UPDATE hermes_docs.pages SET parent = ${existing.parent} WHERE parent = ${slug}`;
      await sql`UPDATE hermes_docs.pages SET deleted = true, parent = '', version = version + 1, updated_at = now(), updated_by = ${user.playerName} WHERE slug = ${slug}`;
      await sql`INSERT INTO hermes_docs.versions (slug, version, title, body, author) VALUES (${slug}, ${existing.version + 1}, ${existing.title}, ${existing.body}, ${user.playerName})`;
    });
    return answer({ success: true });
  }

  async function uploadImage(request: Request, user: DocsUser) {
    const type = (request.headers.get('content-type') ?? '').split(';')[0].trim().toLowerCase();
    if (Number(request.headers.get('content-length') ?? 0) > MAX_IMAGE) return fail('The image is larger than 8 MB.', 413);
    const data = new Uint8Array(await request.arrayBuffer());
    if (data.length > MAX_IMAGE) return fail('The image is larger than 8 MB.', 413);
    if (!IMAGE_TYPES[type]?.(data)) return fail('Only PNG, JPEG, GIF and WebP images can be used.', 415);
    const id = (await sha256(data)).slice(0, 32);
    await db`INSERT INTO hermes_docs.images (id, type, data, uploaded_by) VALUES (${id}, ${type}, ${Buffer.from(data)}, ${user.playerName}) ON CONFLICT DO NOTHING`;
    return answer({ url: `/api/docs/images/${id}` });
  }

  const isPublicImage = async (id: string) => /^[0-9a-f]{32}$/.test(id)
    && (await Promise.all([...PUBLIC_PAGES].map(page))).some((entry) => entry && !entry.deleted && entry.body.includes(`/api/docs/images/${id}`));

  async function image(id: string) {
    const [row] = await db`SELECT type, data FROM hermes_docs.images WHERE id = ${id}`;
    if (!row) return fail('This image does not exist.', 404);
    return new Response(row.data, { headers: { 'Content-Type': row.type, 'Cache-Control': 'private, max-age=31536000, immutable', 'X-Content-Type-Options': 'nosniff' } });
  }

  async function startFile(body: Record<string, unknown>, user: DocsUser) {
    const name = String(body.name ?? '').replace(/[\p{Cc}/\\]/gu, '').trim().slice(0, 200);
    const size = Number(body.size);
    if (!name) return fail('The file needs a name.');
    if (!Number.isSafeInteger(size) || size <= 0) return fail('The file is empty.');
    if (size > MAX_FILE) return fail('The file is larger than 2 GB.', 413);
    await db`DELETE FROM hermes_docs.files WHERE NOT complete AND uploaded_at < now() - interval '1 day'`;
    const id = Buffer.from(crypto.getRandomValues(new Uint8Array(16))).toString('hex');
    await db`INSERT INTO hermes_docs.files (id, name, size, uploaded_by) VALUES (${id}, ${name}, ${size}, ${user.playerName})`;
    return answer({ id });
  }

  async function uploadPart(request: Request, id: string, part: number) {
    if (!FILE_ID.test(id) || !Number.isInteger(part) || part < 0 || part >= MAX_FILE / MAX_PART) return fail('Not found', 404);
    if (Number(request.headers.get('content-length') ?? 0) > MAX_PART) return fail('This piece of the file is too large.', 413);
    const data = Buffer.from(await request.arrayBuffer());
    if (data.length > MAX_PART) return fail('This piece of the file is too large.', 413);
    const saved = await db`INSERT INTO hermes_docs.file_parts (file_id, part, data) SELECT id, ${part}, ${data} FROM hermes_docs.files WHERE id = ${id} AND NOT complete
      ON CONFLICT (file_id, part) DO UPDATE SET data = excluded.data RETURNING part`;
    return saved.length ? answer({ success: true }) : fail('This upload does not exist anymore.', 404);
  }

  async function finishFile(id: string) {
    const saved = await db`UPDATE hermes_docs.files SET complete = true WHERE id = ${id}
      AND size = (SELECT coalesce(sum(length(data)), 0) FROM hermes_docs.file_parts WHERE file_id = ${id}) RETURNING id`;
    return saved.length ? answer({ url: `/api/docs/files/${id}` }) : fail('The file did not arrive completely.');
  }

  async function file(id: string) {
    const [row] = await db`SELECT name FROM hermes_docs.files WHERE id = ${id} AND complete`;
    if (!row) return fail('This file does not exist.', 404);
    let part = 0;
    const data = new ReadableStream<Uint8Array>({
      async pull(controller) {
        const [next] = await db`SELECT data FROM hermes_docs.file_parts WHERE file_id = ${id} AND part = ${part++}`;
        if (next) controller.enqueue(next.data);
        else controller.close();
      }
    }, { highWaterMark: 1 });
    // Always a download, so that an uploaded page cannot run as part of Hermes.
    const name = encodeURIComponent(row.name).replace(/['()*]/g, (letter) => `%${letter.charCodeAt(0).toString(16)}`);
    return new Response(data, { headers: { 'Content-Type': 'application/octet-stream', 'Content-Disposition': `attachment; filename*=UTF-8''${name}`, 'Cache-Control': 'private, no-store', 'X-Content-Type-Options': 'nosniff' } });
  }

  async function reference(request: Request) {
    const fresh = await loadCatalog(request).catch(() => null);
    if (fresh && Array.isArray(fresh.actions)) {
      const data = Object.fromEntries(REFERENCES.map(({ id }) => [id, fresh[id] ?? []]));
      const [stored] = await db`INSERT INTO hermes_docs.catalog (id, data) VALUES (1, ${db.json(data as never)}) ON CONFLICT (id) DO UPDATE SET data = excluded.data, updated_at = now() RETURNING updated_at`;
      return answer({ ...data, updatedAt: stored.updated_at, live: true });
    }
    const stored = await storedCatalog();
    return answer({ actions: [], conditions: [], objectives: [], ...stored?.data, updatedAt: stored?.updated_at ?? null, live: false });
  }

  /** Only the text, not who wrote it. */
  async function publicPage(slug: string) {
    const found = PUBLIC_PAGES.has(slug) ? await page(slug) : undefined;
    return found && !found.deleted ? answer({ slug, title: found.title, body: found.body }) : fail('Log in to read the documentation.', 401);
  }

  async function api(request: Request, url: URL) {
    if (request.method === 'GET' && url.pathname.startsWith('/api/docs/public/')) return await publicPage(url.pathname.slice('/api/docs/public/'.length));
    const user = await authenticate(request);
    const [area = '', name = '', detail = '', extra = ''] = url.pathname.split('/').slice(3).map(decodeURIComponent);
    const { method } = request;
    if (!user || !hasRole(user.role, 'VIEWER')) {
      if (method === 'GET' && area === 'images' && await isPublicImage(name)) return await image(name);
      return fail('Log in to read the documentation.', 401);
    }
    if (method === 'GET') {
      if (!area) return answer((await pages()).map(({ body, ...entry }) => pageDto(entry)));
      if (area === 'search') return answer(search((await pages()).filter((entry) => !entry.deleted), url.searchParams.get('q') ?? ''));
      if (area === 'reference') return await reference(request);
      if (area === 'images') return await image(name);
      if (area === 'files' && !detail) return await file(name);
      if (area === 'page' && !detail) {
        const found = await page(name);
        return found ? answer(pageDto(found)) : fail('This page does not exist.', 404);
      }
      if (area === 'page' && detail === 'versions') {
        if (!extra) return answer(await db`SELECT version, title, author, saved_at AS "savedAt" FROM hermes_docs.versions WHERE slug = ${name} ORDER BY version DESC LIMIT 200`);
        const [row] = await db`SELECT version, title, body, author, saved_at AS "savedAt" FROM hermes_docs.versions WHERE slug = ${name} AND version = ${Number(extra) || 0}`;
        return row ? answer(row) : fail('This version does not exist.', 404);
      }
      return fail('Not found', 404);
    }
    // A new key replaces the old one, so that a link that got around can be shut off.
    if (area === 'key' && method === 'POST') {
      const key = Buffer.from(crypto.getRandomValues(new Uint8Array(24))).toString('base64url');
      await db`INSERT INTO hermes_docs.read_keys (player_id, hash) VALUES (${user.playerId}, ${await sha256(key)}) ON CONFLICT (player_id) DO UPDATE SET hash = excluded.hash, created_at = now()`;
      return answer({ key });
    }
    if (!hasRole(user.role, 'EDITOR')) return fail('Only editors can change the documentation.', 403);
    if (area === 'images' && method === 'POST') return await uploadImage(request, user);
    if (area === 'files') {
      if (method === 'POST') return name ? await finishFile(name) : await startFile(await request.json(), user);
      if (method === 'PUT' && detail) return await uploadPart(request, name, Number(detail));
    }
    if (area === 'order' && method === 'PUT') return await order(await request.json());
    if (area === 'page' && !detail) {
      if (!SLUG.test(name)) return fail('This address cannot be used for a page.');
      if (method === 'PUT') return await save(name, await request.json(), user);
      if (method === 'DELETE') return await remove(name, user);
    }
    return fail('Not found', 404);
  }

  /** The documentation as plain Markdown for AI tools, see llmstxt.org. */
  async function plain(request: Request, url: URL) {
    const given = url.searchParams.get('key') || /^Bearer (.+)$/.exec(request.headers.get('authorization') ?? '')?.[1] || '';
    if (!await mayReadPlain(request, given)) return text('The documentation is only for the team. Create a link for AI tools in Hermes, under Docs.', 401);
    const [all, stored] = [(await pages()).filter((entry) => !entry.deleted), await storedCatalog()];
    const query = url.searchParams.has('key') ? `?key=${encodeURIComponent(given)}` : '';
    if (url.pathname === '/llms.txt') return text(llmsIndex(all, Boolean(stored), (slug) => `${publicOrigin(request, url)}/docs/${slug}.md${query}`));
    /** Links between pages only work in Hermes, so they lead to the Markdown here. */
    const links = (markdown: string) => markdown.replace(/\]\(\?view=docs&page=([a-z0-9_-]+)[^)\s]*\)/g, (_, slug) => `](${publicOrigin(request, url)}/docs/${slug}.md${query})`);
    const references = REFERENCES.map(({ id, title }) => ({ slug: `reference-${id}`, title, markdown: () => referenceMarkdown(id, stored?.data ?? {}, all) }));
    if (url.pathname === '/llms-full.txt') {
      return text(links([...inOrder(all).map(({ entry }) => pageMarkdown(entry)), ...references.map(({ markdown }) => markdown())].join('\n\n---\n\n')));
    }
    const slug = url.pathname.slice('/docs/'.length, -'.md'.length);
    const generated = references.find((entry) => entry.slug === slug);
    if (generated) return text(links(generated.markdown()));
    const found = all.find((entry) => entry.slug === slug);
    return found ? text(links(pageMarkdown(found))) : text('This page does not exist.', 404);
  }

  async function mayReadPlain(request: Request, key: string) {
    if (key) {
      const [row] = await db`SELECT coalesce(p.web_role, '') AS role FROM hermes_docs.read_keys k JOIN Players p ON p.player_id::text = k.player_id WHERE k.hash = ${await sha256(key)}`;
      return Boolean(row) && hasRole(String(row.role).trim().toUpperCase(), 'VIEWER');
    }
    const user = await authenticate(request);
    return Boolean(user && hasRole(user.role, 'VIEWER'));
  }

  return {
    handles: (path: string) => path === '/api/docs' || path.startsWith('/api/docs/') || path === '/llms.txt' || path === '/llms-full.txt' || /^\/docs\/[^/]+\.md$/.test(path),
    async handle(request: Request, url: URL) {
      await prepare();
      return url.pathname.startsWith('/api/') ? await api(request, url) : await plain(request, url);
    }
  };
}

export async function createTables(db: Sql) {
  await db.begin(async (sql) => {
    await sql`SELECT pg_advisory_xact_lock(hashtext('hermes_docs'))`;
    await sql.unsafe(`
      CREATE SCHEMA IF NOT EXISTS hermes_docs;
      CREATE TABLE IF NOT EXISTS hermes_docs.pages (
        slug text PRIMARY KEY, parent text NOT NULL DEFAULT '', title text NOT NULL, body text NOT NULL, position int NOT NULL DEFAULT 0, topics text[] NOT NULL DEFAULT '{}',
        version int NOT NULL, updated_at timestamptz NOT NULL DEFAULT now(), updated_by text NOT NULL, deleted boolean NOT NULL DEFAULT false);
      CREATE TABLE IF NOT EXISTS hermes_docs.versions (
        slug text NOT NULL, version int NOT NULL, title text NOT NULL, body text NOT NULL, author text NOT NULL, saved_at timestamptz NOT NULL DEFAULT now(), PRIMARY KEY (slug, version));
      CREATE TABLE IF NOT EXISTS hermes_docs.images (id text PRIMARY KEY, type text NOT NULL, data bytea NOT NULL, uploaded_by text NOT NULL, uploaded_at timestamptz NOT NULL DEFAULT now());
      CREATE TABLE IF NOT EXISTS hermes_docs.files (
        id text PRIMARY KEY, name text NOT NULL, size bigint NOT NULL, complete boolean NOT NULL DEFAULT false, uploaded_by text NOT NULL, uploaded_at timestamptz NOT NULL DEFAULT now());
      CREATE TABLE IF NOT EXISTS hermes_docs.file_parts (
        file_id text NOT NULL REFERENCES hermes_docs.files ON DELETE CASCADE, part int NOT NULL, data bytea NOT NULL, PRIMARY KEY (file_id, part));
      CREATE TABLE IF NOT EXISTS hermes_docs.catalog (id int PRIMARY KEY, data jsonb NOT NULL, updated_at timestamptz NOT NULL DEFAULT now());
      CREATE TABLE IF NOT EXISTS hermes_docs.read_keys (player_id text PRIMARY KEY, hash text NOT NULL, created_at timestamptz NOT NULL DEFAULT now());
    `);
  });
}

function pageDto({ updated_at, updated_by, ...entry }: Omit<Page, 'body'> & { body?: string }) {
  return { ...entry, updatedAt: updated_at, updatedBy: updated_by };
}

/** @return whether a page is the other one or somewhere below it */
export function isInside(pages: Array<{ slug: string; parent: string }>, slug: string, other: string) {
  const seen = new Set<string>();
  for (let current = slug; current && !seen.has(current); current = pages.find((entry) => entry.slug === current)?.parent ?? '') {
    if (current === other) return true;
    seen.add(current);
  }
  return false;
}

/** Pages with every word of the search. Those with it in the title come first. */
export function search(pages: Array<Pick<Page, 'slug' | 'title' | 'body'>>, query: string) {
  const words = query.toLowerCase().split(/\s+/).filter(Boolean).slice(0, 10);
  if (words.length === 0) return [];
  return pages.flatMap(({ slug, title, body: markdown }) => {
    const body = readable(markdown);
    const [inTitle, inBody] = [title.toLowerCase(), body.toLowerCase()];
    if (!words.every((word) => inTitle.includes(word) || inBody.includes(word))) return [];
    const at = Math.max(0, inBody.indexOf(words.find((word) => inBody.includes(word)) ?? ''));
    const from = Math.max(0, at - 50);
    const heading = body.slice(0, at + 1).split('\n').findLast((line) => /^#{1,6} /.test(line))?.replace(/^#+ /, '');
    const snippet = `${from > 0 ? '…' : ''}${body.slice(from, at + 110).replace(/[#*`|>]+|:::\w*/g, ' ').replace(/\s+/g, ' ').trim()}`;
    return [{ slug, title, heading, snippet, score: words.filter((word) => inTitle.includes(word)).length }];
  }).sort((left, right) => right.score - left.score || left.title.localeCompare(right.title)).slice(0, 40).map(({ score, ...hit }) => hit);
}

/** The pages in the order of the contents, with how deep they are in it. */
export function inOrder<T extends { slug: string; parent: string; position: number; title: string }>(pages: T[]) {
  const result: Array<{ entry: T; depth: number }> = [];
  const shown = pages.filter(({ slug }) => !NOTE.test(slug));
  const known = new Set(shown.map(({ slug }) => slug));
  const add = (parent: string, depth: number) => shown.filter((entry) => (known.has(entry.parent) ? entry.parent : '') === parent)
    .sort((left, right) => left.position - right.position || left.title.localeCompare(right.title))
    .forEach((entry) => { result.push({ entry, depth }); add(entry.slug, depth + 1); });
  add('', 0);
  return result;
}

function llmsIndex(pages: Page[], withReference: boolean, link: (slug: string) => string) {
  return [
    '# Erethon', '', '> Documentation for the content and server team of Erethon, a German Minecraft RPG server. Some pages are in German, others in English.', '',
    `Everything in one file: ${link('x').replace('/docs/x.md', '/llms-full.txt')}`, '', '## Pages', '',
    ...inOrder(pages).map(({ entry, depth }) => `${'  '.repeat(depth)}- [${entry.title}](${link(entry.slug)})`),
    ...(withReference ? ['', '## QuestsXL reference', '', ...REFERENCES.map(({ id, title }) => `- [${title}](${link(`reference-${id}`)}): every one that the server knows, with its fields and examples`)] : [])
  ].join('\n');
}

const pageMarkdown = ({ title, body }: Page) => `# ${title}\n\n${readable(body)}`;

/** The editor writes `<name>` as an entity. */
const readable = (markdown: string) => markdown.replaceAll('&lt;', '<').replaceAll('&gt;', '>').replaceAll('&nbsp;', ' ').replaceAll('&amp;', '&');

export function referenceMarkdown(kind: string, catalog: Catalog, pages: Array<Pick<Page, 'slug' | 'body'>>) {
  const { single, title } = REFERENCES.find(({ id }) => id === kind)!;
  const notes = new Map(pages.map(({ slug, body }) => [slug, body]));
  const cell = (value: unknown) => String(value ?? '').replaceAll('|', '\\|').replace(/\s*\n\s*/g, ' ');
  return [`# ${title}`, ...(catalog[kind] as Component[] ?? []).map((entry) => [
    `## ${entry.id}`,
    entry.description,
    entry.params?.length && ['| Field | Description | Default | Required |', '| --- | --- | --- | --- |',
      ...entry.params.map((param) => `| ${cell(param.name)} | ${cell(param.description)} | ${cell(param.default ?? param.defaultValue)} | ${param.required ? 'yes' : 'no'} |`)].join('\n'),
    entry.shortExample && `\`\`\`yaml\n${entry.shortExample}\n\`\`\``,
    entry.longExample?.length && `\`\`\`yaml\n${entry.longExample.join('\n')}\n\`\`\``,
    notes.get(`ref-${single}-${entry.id}`)
  ].filter(Boolean).join('\n\n'))].join('\n\n');
}

function publicOrigin(request: Request, url: URL) {
  return `${request.headers.get('x-forwarded-proto') ?? url.protocol.replace(':', '')}://${request.headers.get('host') ?? url.host}`;
}

async function sha256(data: string | Uint8Array) {
  return Buffer.from(await crypto.subtle.digest('SHA-256', typeof data === 'string' ? new TextEncoder().encode(data) : data as BufferSource)).toString('hex');
}

const answer = (body: unknown, status = 200) => new Response(JSON.stringify(body), { status, headers: { 'Content-Type': 'application/json; charset=utf-8', 'Cache-Control': 'private, no-store' } });
const fail = (error: string, status = 400) => answer({ error }, status);
const text = (body: string, status = 200) => new Response(body, { status, headers: { 'Content-Type': 'text/plain; charset=utf-8', 'Cache-Control': 'private, no-store', 'X-Robots-Tag': 'noindex', 'Referrer-Policy': 'no-referrer' } });
