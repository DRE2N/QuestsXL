import { Node, mergeAttributes } from '@tiptap/core';
import Image from '@tiptap/extension-image';
import { Link } from '@tiptap/extension-link';
import { OrderedList } from '@tiptap/extension-list';
import { TableKit } from '@tiptap/extension-table';
import { Markdown } from '@tiptap/markdown';
import StarterKit from '@tiptap/starter-kit';

export const NOTE_KINDS = [
  { value: 'note', label: 'Note' },
  { value: 'tip', label: 'Tip' },
  { value: 'caution', label: 'Caution' }
] as const;
const NOTE_START = /^:::(note|info|tip|caution|warning|danger)[ \t]*([^\n]*)\n/;
const ALIASES: Record<string, string> = { info: 'note', warning: 'caution', danger: 'caution' };

/** A box around text, written as `:::note Title` up to a line with `:::`. */
export const NoteBox = Node.create({
  name: 'noteBox',
  group: 'block',
  content: 'block+',
  defining: true,
  addAttributes: () => ({
    kind: { default: 'note', parseHTML: (element) => element.getAttribute('data-kind') || 'note', renderHTML: ({ kind }) => ({ 'data-kind': kind }) },
    title: { default: '', parseHTML: (element) => element.getAttribute('data-title') || '', renderHTML: ({ title }) => title ? { 'data-title': title } : {} }
  }),
  parseHTML: () => [{ tag: 'aside[data-kind]' }],
  renderHTML: ({ HTMLAttributes }) => ['aside', mergeAttributes(HTMLAttributes), 0],
  markdownTokenName: 'noteBox',
  markdownTokenizer: {
    name: 'noteBox',
    level: 'block',
    start: (source: string) => source.search(/^:::[a-z]/m),
    tokenize: (source, _tokens, lexer) => {
      const open = NOTE_START.exec(source);
      if (!open) return undefined;
      const rest = source.slice(open[0].length);
      const close = /^:::[ \t]*(?:\n|$)/m.exec(rest);
      if (!close) return undefined;
      return {
        type: 'noteBox',
        raw: open[0] + rest.slice(0, close.index + close[0].length),
        attributes: { kind: ALIASES[open[1]] ?? open[1], title: open[2].trim() },
        tokens: lexer.blockTokens(rest.slice(0, close.index).trim())
      };
    }
  },
  parseMarkdown: (token, helpers) => {
    const content = helpers.parseChildren(token.tokens ?? []);
    return helpers.createNode('noteBox', token.attributes, content.length ? content : [{ type: 'paragraph' }]);
  },
  renderMarkdown: (node, helpers) =>
    `:::${node.attrs?.kind ?? 'note'}${node.attrs?.title ? ` ${node.attrs.title}` : ''}\n${helpers.renderChildren(node.content ?? [], '\n\n')}\n:::`
});

/** Its own reader of Markdown moves code in a numbered list to the right and loses code that is nested deeper. This reads them like bullet lists. */
const NumberedList = OrderedList.extend({
  markdownTokenizer: null as never,
  parseMarkdown: (token, helpers) => token.type !== 'list' || !token.ordered ? [] : {
    type: 'orderedList',
    attrs: { start: Number(token.start) || 1 },
    content: helpers.parseChildren(token.items ?? [])
  }
});

/** Everything a page can contain. The editor, the reader and the tests share it. */
export const docsExtensions = () => [
  StarterKit.configure({ link: false, underline: false, orderedList: false }),
  // What is typed after a link is not part of it.
  Link.extend({ inclusive: false }).configure({ openOnClick: false, protocols: ['http', 'https', 'mailto'] }),
  NumberedList,
  TableKit.configure({ table: { resizable: false } }),
  Image,
  NoteBox,
  Markdown
];
