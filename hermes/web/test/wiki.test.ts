import { describe, expect, test } from 'bun:test';
import { articleName, articleOptions, continueList, joinTitle, linkTo, mentions, parseMarkdown, readArticle, searchArticles, splitTitle, typedLink, withTitles, writeArticle } from '../src/model/wiki';

const file = (id: string, name: string) => ({ type: 'wikiArticles', path: `${id}.yml`, id, name });
const OPTIONS = articleOptions([file('world', 'en=The World; de=Die Welt'), file('factions', 'en=Factions; de=Fraktionen'), file('old_roads', 'en=Old Roads')], 'en');

describe('wiki', () => {
  // The server has the same check in WikiArticlesTest.
  test('articles are written like on the server', () => {
    expect(writeArticle({ parent: 'lore', first: true, en: '# A\n\nb', de: '' })).toBe('parent: "lore"\nfirst: true\nen: |2+\n  # A\n\n  b\nde: ""\n');
  });

  test('nothing gets lost while typing', () => {
    for (const en of ['# A', '# A \n\n', '\n\n', '  indented\n\n\n', '# A\n\n- x: "y" # z\n\t- tab\n \n', 'a\n']) {
      const article = { parent: '', first: false, en, de: '# Ä\n\n\n' };
      expect(readArticle(writeArticle(article))).toEqual({ ...article, error: undefined });
    }
    for (const [title, body] of [['A', ''], ['A ', '\n\nb\n'], ['', 'b'], [' ', 'x']]) expect(splitTitle(joinTitle(title, body))).toEqual({ title, body });
  });

  test('titles', () => {
    const copy = withTitles(writeArticle({ parent: '', first: false, en: '# A\n\nb', de: '' }), { en: 'C', de: 'D' });
    expect(readArticle(copy)).toMatchObject({ en: '# C\n\nb', de: '# D' });
    expect(articleName(copy)).toBe('en=C; de=D');
    expect(articleOptions([file('world', 'en=The World; de=Die Welt'), file('old_roads', 'en=Old Roads')], 'de').map(({ title }) => title)).toEqual(['Die Welt', 'Old Roads']);
  });

  test('links', () => {
    expect(typedLink('see [[old r', 11)).toEqual({ start: 4, query: 'old r' });
    expect(typedLink('see [[old]] r', 13)).toBeUndefined();
    expect(searchArticles(OPTIONS, 'roads old').map(({ id }) => id)).toEqual(['old_roads']);
    expect(linkTo('a [b]', 'wiki:b')).toBe('[a \\[b\\]](wiki:b)');
    const text = 'Old [factions](wiki:factions) use the old roads. Factions!';
    expect(mentions(text, OPTIONS, 'world').map(({ option, start, end }) => [option.id, text.slice(start, end)])).toEqual([['old_roads', 'old roads']]);
    expect(mentions('Satisfactions', OPTIONS, 'world')).toEqual([]);
  });

  test('lists continue', () => {
    expect(continueList('- a', 3)).toEqual({ start: 3, end: 3, insert: '\n- ' });
    expect(continueList('x\n2. a', 6)?.insert).toBe('\n3. ');
    expect(continueList('- a\n- ', 6)).toEqual({ start: 4, end: 6, insert: '' });
    expect(continueList('a', 1)).toBeUndefined();
  });

  test('preview', () => {
    expect(parseMarkdown('Hi **{{player}}**.\nGo to [the *World*](wiki:world)\n\n## More\n1. One\n- Two\n  - Three')).toEqual([
      { kind: 'text', marker: undefined, parts: [{ text: 'Hi ' }, { text: '{{player}}', bold: true }, { text: '. Go to ' }, { text: 'the World', target: 'wiki:world' }] },
      { kind: 'heading', parts: [{ text: 'More' }] },
      { kind: 'number', marker: '1.', parts: [{ text: 'One' }] },
      { kind: 'bullet', marker: '•', parts: [{ text: 'Two' }] },
      { kind: 'bullet', marker: '–', parts: [{ text: 'Three' }] }
    ]);
  });
});
