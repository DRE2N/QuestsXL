import { describe, expect, test } from 'bun:test';
import { MarkdownManager } from '@tiptap/markdown';
import { createDocs, isInside, search } from '../docs';
import { docsExtensions } from '../src/components/docs/extensions';
import { cleanSlug, docsTarget } from '../src/model/docs';

const markdown = new MarkdownManager({ extensions: docsExtensions() });

describe('docs', () => {
  // Every save writes the whole page again, so nothing may get lost or move.
  test.each([
    '1. A\n   ```yaml\n   a:\n     b: 1\n   ```\n2. B',
    '1. A\n   - x\n     ```\n     q\n       z\n     ```',
    '3. Run **/q sync** and `x`\n4. [Link](?view=docs&page=a)\n   1. *C*\n   2. D',
    ':::caution Title\nText\n\n- one\n- two\n:::\n\nAfter',
    'Run **/q ibc create &lt;Name&gt;** with `a|b` and [Quests](?view=docs&page=quests#start)',
    '[Pack (2).zip](/api/docs/files/0a "42 MB") text',
    '```yaml\nmessage: <red>Hi\n\n:::note\n```'
  ])('pages stay as they are: %p', (text) => {
    expect(markdown.serialize(markdown.parse(text))).toBe(text);
  });

  test('tables keep what is in them', () => {
    const once = markdown.serialize(markdown.parse('| `a` | B |\n|---|---|\n| x \\| y | `1|2` |'));
    expect(once).toContain('x \\| y');
    expect(markdown.serialize(markdown.parse(once))).toBe(once);
  });

  test('a page cannot be put below itself', () => {
    const pages = [{ slug: 'a', parent: '' }, { slug: 'b', parent: 'a' }, { slug: 'c', parent: 'b' }];
    expect(isInside(pages, 'c', 'a')).toBe(true);
    expect(isInside(pages, 'a', 'c')).toBe(false);
  });

  test('addresses of the old site and dangerous links', () => {
    expect(cleanSlug('/Aether/ai_goals/')).toBe('aether-ai-goals');
    expect(docsTarget('?view=docs&page=a#b', 'https://h.de')).toEqual({ kind: 'page', slug: 'a', anchor: 'b' });
    expect(docsTarget('?type=quests', 'https://h.de')).toEqual({ kind: 'content', type: 'quests', path: '' });
    expect(docsTarget('?view=locations', 'https://h.de')).toEqual({ kind: 'view', view: 'locations' });
    expect(docsTarget('javascript:alert(1)', 'https://h.de')).toBeNull();
  });

  test('search needs every word and prefers titles', () => {
    const pages = [{ slug: 'a', title: 'Mobs', body: 'quest &lt;name&gt;' }, { slug: 'b', title: 'Quest', body: 'text' }];
    expect(search(pages, 'quest').map(({ slug }) => slug)).toEqual(['b', 'a']);
    expect(search(pages, 'quest <name>').map(({ slug }) => slug)).toEqual(['a']);
  });
});

test('without an account only the public page can be read', async () => {
  const rows = [{ slug: 'grundlagen', title: 'A', body: 'x', deleted: false, updated_by: 'Name' }, { slug: 'secret', title: 'B', body: 'y', deleted: false }];
  const db = Object.assign(async (_: unknown, slug: string) => rows.filter((row) => row.slug === slug), { begin: async () => undefined });
  const docs = createDocs({ db: db as never, authenticate: async () => null, loadCatalog: async () => null });
  const get = async (path: string) => { const url = new URL(`https://h.de${path}`); const response = await docs.handle(new Request(url), url); return { status: response.status, text: await response.text() }; };
  expect(await get('/api/docs/public/grundlagen')).toEqual({ status: 200, text: '{"slug":"grundlagen","title":"A","body":"x"}' });
  for (const path of ['/api/docs', '/api/docs/public/secret', '/api/docs/page/grundlagen', '/api/docs/page/secret', '/api/docs/search?q=y', '/docs/secret.md', `/api/docs/images/${'a'.repeat(32)}`, `/api/docs/files/${'a'.repeat(32)}`]) expect((await get(path)).status).toBe(401);
});
