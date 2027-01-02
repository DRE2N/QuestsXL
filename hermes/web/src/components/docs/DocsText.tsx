import { useLayoutEffect, useMemo, useRef, type MouseEvent } from 'react';
import { getSchema } from '@tiptap/core';
import { MarkdownManager } from '@tiptap/markdown';
import { DOMSerializer, Node } from '@tiptap/pm/model';
import { docsTarget, headingId, isFileLink } from '../../model/docs';
import { useDocs } from './DocsContext';
import { docsExtensions } from './extensions';
import './docs.css';

const extensions = docsExtensions();
const schema = getSchema(extensions);
const markdown = new MarkdownManager({ extensions });

export type Heading = { id: string; text: string; level: number };

export function docsHeadings(body: string): Heading[] {
  return read(body).headings;
}

function read(body: string) {
  const headings: Heading[] = [];
  let doc: Node;
  try {
    doc = Node.fromJSON(schema, markdown.parse(body));
  } catch {
    // Never hide a page because of one part that cannot be read.
    doc = schema.node('doc', null, [schema.node('codeBlock', null, body ? [schema.text(body)] : [])]);
  }
  const used = new Map<string, number>();
  doc.descendants((node) => {
    if (node.type.name !== 'heading') return true;
    const id = headingId(node.textContent), count = used.get(id) ?? 0;
    used.set(id, count + 1);
    headings.push({ id: count ? `${id}-${count}` : id, text: node.textContent, level: node.attrs.level });
    return false;
  });
  return { doc, headings };
}

/** A page to read. */
export function DocsText({ body, anchor }: { body: string; anchor?: string }) {
  const host = useRef<HTMLDivElement>(null);
  const { openPage, openFile, openView } = useDocs();
  const { doc, headings } = useMemo(() => read(body), [body]);
  useLayoutEffect(() => {
    const element = host.current!;
    element.replaceChildren(DOMSerializer.fromSchema(schema).serializeFragment(doc.content));
    element.querySelectorAll('h1, h2, h3, h4, h5, h6').forEach((heading, index) => { heading.id = headings[index]?.id ?? ''; });
    element.querySelectorAll('table').forEach((table) => {
      const scroll = document.createElement('div');
      scroll.className = 'docsTable';
      table.replaceWith(scroll);
      scroll.append(table);
    });
    element.querySelectorAll('a').forEach((link) => {
      if (!isFileLink(link.getAttribute('href') ?? '')) return;
      link.download = '';
      link.removeAttribute('target');
    });
    element.querySelectorAll('pre').forEach((block) => {
      const copy = document.createElement('button');
      copy.type = 'button';
      copy.className = 'docsCopy';
      copy.textContent = 'Copy';
      block.append(copy);
    });
  }, [doc, headings]);
  useLayoutEffect(() => { if (anchor) scrollToAnchor(host.current, anchor); }, [doc, anchor]);

  const onClick = (event: MouseEvent) => {
    const clicked = event.target as HTMLElement;
    if (clicked.matches('.docsCopy')) {
      void navigator.clipboard.writeText(clicked.parentElement!.querySelector('code')?.textContent ?? '').then(() => {
        clicked.textContent = 'Copied';
        window.setTimeout(() => { clicked.textContent = 'Copy'; }, 1500);
      });
      return;
    }
    const href = clicked.closest('a')?.getAttribute('href');
    if (!href || isFileLink(href) || event.ctrlKey || event.metaKey || event.shiftKey) return;
    event.preventDefault();
    const target = docsTarget(href, window.location.origin);
    if (target?.kind === 'page') openPage(target.slug, target.anchor);
    else if (target?.kind === 'content') openFile(target.type, target.path);
    else if (target?.kind === 'view') openView(target.view);
    else if (target?.kind === 'anchor') scrollToAnchor(host.current, target.anchor);
    else if (target) window.open(target.url, '_blank', 'noopener,noreferrer');
  };
  return <div ref={host} className="docsText" onClick={onClick} />;
}

export function scrollToAnchor(within: ParentNode | null, anchor: string) {
  within?.querySelector(`#${CSS.escape(anchor)}`)?.scrollIntoView({ block: 'start' });
}
