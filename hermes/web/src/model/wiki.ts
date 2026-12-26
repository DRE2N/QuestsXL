import { parseDocument } from 'yaml';
import type { ContentItem } from '../api/types';
import { LANGUAGES, readTranslation, type Language } from '../lib/translations';

export const WIKI = 'wikiArticles';

/** `parent` is the ID of the article it belongs to. `first` puts it on top of its list. The texts are Markdown that begins with the title. */
export type Article = { parent: string; first: boolean; en: string; de: string };
/** An article that can be linked, with its title in the language that is being edited. */
export type ArticleOption = { id: string; title: string };

/** The server writes articles in exactly the same way, so that unchanged ones are not seen as edited. */
export function writeArticle({ parent, first, ...texts }: Article) {
  return [
    parent && `parent: ${JSON.stringify(parent)}\n`,
    first && 'first: true\n',
    ...LANGUAGES.map(({ id }) => texts[id] ? `${id}: |2+\n${texts[id].split('\n').map((line) => line ? `  ${line}\n` : '\n').join('')}` : `${id}: ""\n`)
  ].filter(Boolean).join('');
}

export function readArticle(yaml: string): Article & { error?: string } {
  const doc = parseDocument(yaml || '{}');
  const data = doc.errors.length === 0 ? doc.toJS() ?? {} : {};
  // The last line break belongs to YAML.
  const text = (language: Language) => String(data[language] ?? '').replace(/\n$/, '');
  return { parent: String(data.parent ?? ''), first: data.first === true, en: text('en'), de: text('de'), error: doc.errors[0]?.message };
}

export function splitTitle(markdown: string) {
  const match = /^\s*#[ \t](.*)(?:\n\n?|$)/.exec(markdown);
  return match ? { title: match[1], body: markdown.slice(match[0].length) } : { title: '', body: markdown };
}

export function joinTitle(title: string, body: string) {
  if (!title) return body;
  return body ? `# ${title}\n\n${body}` : `# ${title}`;
}

/** Sets the titles of a new article or a copy. */
export function withTitles(yaml: string, titles: Partial<Record<Language, string>>) {
  const { error, ...article } = readArticle(yaml);
  if (error) return yaml;
  for (const { id } of LANGUAGES) if (titles[id]) article[id] = joinTitle(titles[id], splitTitle(article[id]).body);
  return writeArticle(article);
}

/** The titles in the form that the server uses for names. */
export function articleName(yaml: string) {
  const article = readArticle(yaml);
  return LANGUAGES.map(({ id }) => [id, splitTitle(article[id]).title.trim().replace(/;/g, ',')]).filter(([, title]) => title).map(([id, title]) => `${id}=${title}`).join('; ') || undefined;
}

export function articleOptions(files: ContentItem[], language: Language): ArticleOption[] {
  return files.map(({ id, name }) => {
    const titles = readTranslation(name);
    return { id: id.toLowerCase(), title: titles[language] || titles.en || titles.de || titles.any || id };
  }).sort((left, right) => left.title.localeCompare(right.title));
}

/** Articles with every word of the search. Those that start with it come first. */
export function searchArticles(options: ArticleOption[], query: string) {
  const wanted = query.trim().toLowerCase();
  const words = wanted.split(/\s+/).filter(Boolean);
  return options.filter(({ id, title }) => words.every((word) => `${title} ${id}`.toLowerCase().includes(word)))
    .sort((left, right) => Number(right.title.toLowerCase().startsWith(wanted)) - Number(left.title.toLowerCase().startsWith(wanted)));
}

export const linkTo = (text: string, target: string) => `[${text.replace(/([[\]])/g, '\\$1')}](${target})`;

/** What is typed after `[[` in front of the cursor. */
export function typedLink(text: string, cursor: number) {
  const match = /\[\[([^[\]\n]*)$/.exec(text.slice(0, cursor));
  return match ? { start: match.index, query: match[1] } : undefined;
}

const LINK = /\[((?:\\.|[^\]\\])*)\]\(\s*([^)\s]*)\s*\)/g;

export function linkedArticles(markdown: string) {
  return [...markdown.matchAll(LINK)].map((match) => match[2]).filter((target) => target.startsWith('wiki:')).map((target) => target.slice('wiki:'.length).toLowerCase());
}

export type Mention = { option: ArticleOption; start: number; end: number };

/** Articles whose title is in the text without a link. */
export function mentions(markdown: string, options: ArticleOption[], ownId: string): Mention[] {
  const linked = new Set([ownId.toLowerCase(), ...linkedArticles(markdown)]);
  // Same length, so that the positions stay right.
  const text = markdown.replace(LINK, (link) => ' '.repeat(link.length)).replace(/^#.*$/gm, (heading) => ' '.repeat(heading.length));
  return options.flatMap((option) => {
    if (linked.has(option.id) || option.title.trim().length < 3) return [];
    const title = option.title.trim().replace(/[.*+?^${}()|[\]\\]/g, '\\$&');
    const found = new RegExp(`(?<![\\p{L}\\p{N}])${title}(?![\\p{L}\\p{N}])`, 'iu').exec(text);
    return found ? [{ option, start: found.index, end: found.index + found[0].length }] : [];
  }).sort((left, right) => left.start - right.start);
}

/** What the Enter key writes in a list: the next bullet, or the end of the list after an empty one. */
export function continueList(text: string, cursor: number) {
  const start = text.lastIndexOf('\n', cursor - 1) + 1;
  const match = /^(\s*)([-*]|(\d+)\.) (.*)$/.exec(text.slice(start, cursor));
  if (!match) return undefined;
  if (!match[4].trim()) return { start, end: cursor, insert: '' };
  return { start: cursor, end: cursor, insert: `\n${match[1]}${match[3] ? `${Number(match[3]) + 1}.` : match[2]} ` };
}

export type Inline = { text: string; bold?: boolean; target?: string };
export type Block = { kind: 'heading' | 'text' | 'bullet' | 'number'; marker?: string; parts: Inline[] };

/** The part of Markdown that the wiki shows. */
export function parseMarkdown(markdown: string): Block[] {
  const blocks: Block[] = [];
  let open: { kind: Block['kind']; marker?: string; lines: string[] } | undefined;
  const close = () => {
    if (open) blocks.push({ kind: open.kind, marker: open.marker, parts: parseInline(open.lines.join(' ')) });
    open = undefined;
  };
  for (const line of markdown.split('\n')) {
    const text = line.trim();
    const heading = /^#{1,6}\s+(.*)$/.exec(text);
    const item = /^([-*+]|(\d+)\.)\s+(.*)$/.exec(text);
    if (!text) close();
    else if (heading) {
      close();
      blocks.push({ kind: 'heading', parts: parseInline(heading[1]) });
    } else if (item) {
      close();
      open = { kind: item[2] ? 'number' : 'bullet', marker: item[2] ? `${item[2]}.` : /^\s/.test(line) ? '–' : '•', lines: [item[3]] };
    } else if (open) open.lines.push(text);
    else open = { kind: 'text', lines: [text.replace(/^>\s?/, '')] };
  }
  close();
  return blocks;
}

function parseInline(text: string, bold = false): Inline[] {
  const parts: Inline[] = [];
  const add = (value: string) => { if (value) parts.push({ text: value.replace(/\\([[\]*_\\])/g, '$1').replace(/(?<![*\p{L}\p{N}])[*_]([^*_]+)[*_](?![*\p{L}\p{N}])/gu, '$1'), ...(bold && { bold }) }); };
  let end = 0;
  for (const match of text.matchAll(/\*\*(.+?)\*\*|\[((?:\\.|[^\]\\])*)\]\(\s*([^)\s]*)\s*\)/g)) {
    add(text.slice(end, match.index));
    if (match[1] !== undefined) parts.push(...parseInline(match[1], true));
    else parts.push(...parseInline(match[2], bold).map((part) => ({ ...part, target: match[3] })));
    end = match.index + match[0].length;
  }
  add(text.slice(end));
  return parts;
}
