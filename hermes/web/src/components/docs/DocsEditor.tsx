import { useEffect, useRef, useState, type ReactNode } from 'react';
import { Button, Menu, MultiSelect, Popover, Select, TextInput, Textarea } from '@mantine/core';
import { IconBlockquote, IconBold, IconBraces, IconCode, IconInfoSquareRounded, IconItalic, IconLink, IconList, IconListNumbers, IconPhoto, IconSourceCode, IconTable } from '@tabler/icons-react';
import Placeholder from '@tiptap/extension-placeholder';
import { EditorContent, useEditor, useEditorState, type Editor, type UseEditorOptions } from '@tiptap/react';
import { apiRaw } from '../../api/client';
import { displayNameOf, searchIndex } from '../../model/contentIndex';
import { REFERENCES, contentLink, LINKED_VIEWS, viewLink, type LinkedView, docsTree, pageLink, type DocsDraft } from '../../model/docs';
import { useDocs } from './DocsContext';
import { NOTE_KINDS, docsExtensions } from './extensions';
import './docs.css';

/** Empty lines at the end are not part of the page. */
const markdownOf = (editor: Editor) => editor.getMarkdown().replace(/(?:\s|&nbsp;)+$/, '');
const WEBSITE = /^(https?:\/\/|mailto:)\S+$/;

/** Writes one page. Without `placed` it is a remark that has no title or place of its own. */
export function DocsEditor({ slug, draft, placed = true, saving, onChange, onSave, onCancel }: {
  slug: string; draft: DocsDraft; placed?: boolean; saving: boolean; onChange: (draft: DocsDraft) => void; onSave: () => void; onCancel: () => void;
}) {
  const { entries, topics, notify } = useDocs();
  const [source, setSource] = useState(false);
  const current = useRef({ draft, onChange });
  current.current = { draft, onChange };
  const fileInput = useRef<HTMLInputElement>(null);
  const [linking, setLinking] = useState(false);

  const upload = async (files: Iterable<File>, target: Editor) => {
    for (const file of files) {
      try {
        const { url } = await (await apiRaw('/api/docs/images', { method: 'POST', headers: { 'Content-Type': file.type }, body: file })).json();
        target.chain().focus().setImage({ src: url, alt: file.name.replace(/\.\w+$/, '') }).run();
      } catch (error) {
        notify(`The image could not be added: ${error instanceof Error ? error.message : String(error)}`, 'error');
      }
    }
  };
  const editorRef = useRef<Editor | null>(null);
  const takeImages = (data: DataTransfer | null) => {
    const images = [...data?.files ?? []].filter((file) => file.type.startsWith('image/'));
    if (images.length === 0 || !editorRef.current) return false;
    void upload(images, editorRef.current);
    return true;
  };
  // They must stay the same, or the editor is set up again with every letter.
  const [options] = useState<UseEditorOptions>(() => ({
    extensions: [...docsExtensions(), Placeholder.configure({ placeholder: placed ? 'Write here. Images can be pasted.' : 'What should others know about it?' })],
    content: draft.body,
    contentType: 'markdown',
    autofocus: draft.title || !placed ? 'start' : false,
    editorProps: {
      attributes: { class: 'docsText', 'aria-label': 'Text of the page' },
      handlePaste: (_, event) => takeImages(event.clipboardData),
      handleDrop: (_, event) => takeImages(event.dataTransfer)
    },
    onUpdate: ({ editor: changed }) => current.current.onChange({ ...current.current.draft, body: markdownOf(changed) })
  }));
  const editor = useEditor(options);
  editorRef.current = editor;
  useEffect(() => {
    if (!source && editor && markdownOf(editor) !== current.current.draft.body) editor.commands.setContent(current.current.draft.body, { contentType: 'markdown', emitUpdate: false });
  }, [source]);

  const parents = docsTree(entries ?? []);
  const inside = new Set([slug]);
  parents.forEach(({ entry }) => { if (inside.has(entry.parent)) inside.add(entry.slug); });
  return (
    <div className={`docsEditor ${placed ? '' : 'small'}`} onKeyDown={(event) => {
      if (!(event.ctrlKey || event.metaKey) || event.key.toLowerCase() !== 's') return;
      // Otherwise the editor beside it would save its draft.
      event.preventDefault();
      event.stopPropagation();
      onSave();
    }}>
      {placed && <>
        <TextInput className="docsTitle" aria-label="Title" placeholder="Title" value={draft.title} autoFocus={!draft.title} onChange={(event) => onChange({ ...draft, title: event.currentTarget.value })} />
        <div className="docsPlace">
          <Select label="Belongs to" placeholder="Top of the contents" searchable clearable value={draft.parent || null} onChange={(parent) => onChange({ ...draft, parent: parent ?? '' })}
            data={parents.filter(({ entry }) => !inside.has(entry.slug)).map(({ entry, depth }) => ({ value: entry.slug, label: `${'   '.repeat(depth)}${entry.title}` }))} />
          <MultiSelect label="Help for" description="The Help button of these editors shows this page." placeholder={draft.topics.length ? undefined : 'No editor'} searchable clearable data={topics} value={draft.topics} onChange={(value) => onChange({ ...draft, topics: value })} />
        </div>
      </>}
      <div className="docsTools" role="toolbar" aria-label="Formatting">
        {editor && !source && <Tools editor={editor} linking={linking} onLinking={setLinking} onImage={() => fileInput.current?.click()} />}
        <button type="button" className="docsSource" aria-pressed={source} title="Edit the Markdown" onClick={() => setSource(!source)}><IconSourceCode size={16} />Markdown</button>
        <input ref={fileInput} hidden type="file" multiple accept="image/png,image/jpeg,image/gif,image/webp" onChange={(event) => { void upload([...event.currentTarget.files ?? []], editor!); event.currentTarget.value = ''; }} />
      </div>
      {source
        ? <Textarea aria-label="Markdown" autosize minRows={placed ? 20 : 5} value={draft.body} onChange={(event) => onChange({ ...draft, body: event.currentTarget.value })} styles={{ input: { fontFamily: 'var(--mantine-font-family-monospace)', fontSize: 13 } }} />
        : <EditorContent editor={editor} className="docsWriting" />}
      <div className="docsActions">
        <Button loading={saving} disabled={!draft.title.trim() || (!placed && !draft.body.trim())} onClick={onSave}>Save</Button>
        <Button variant="subtle" onClick={onCancel}>Discard changes</Button>
      </div>
    </div>
  );
}

const STYLES = [{ value: '0', label: 'Text' }, { value: '2', label: 'Heading' }, { value: '3', label: 'Small heading' }, { value: '4', label: 'Smallest heading' }];

function Tools({ editor, linking, onLinking, onImage }: { editor: Editor; linking: boolean; onLinking: (open: boolean) => void; onImage: () => void }) {
  const state = useEditorState({
    editor,
    selector: ({ editor: now }) => ({
      level: now.isActive('heading') ? String(Math.max(2, Math.min(4, now.getAttributes('heading').level))) : '0', bold: now.isActive('bold'), italic: now.isActive('italic'), code: now.isActive('code'), link: now.isActive('link'),
      bullets: now.isActive('bulletList'), numbers: now.isActive('orderedList'), quote: now.isActive('blockquote'), block: now.isActive('codeBlock'), table: now.isActive('table'), note: now.isActive('noteBox'), noteKind: String(now.getAttributes('noteBox').kind ?? 'note'), noteTitle: String(now.getAttributes('noteBox').title ?? '')
    })
  });
  const run = () => editor.chain().focus();
  // The buttons must not take the selection away from the text.
  const tool = (label: string, icon: ReactNode, active: boolean, action: () => void) => <button type="button" title={label} aria-label={label} aria-pressed={active} onMouseDown={(event) => event.preventDefault()} onClick={action}>{icon}</button>;
  return <>
    <Select aria-label="Style" size="xs" w={140} allowDeselect={false} data={STYLES} value={state.level} onChange={(value) => value === '0' ? run().setParagraph().run() : run().setHeading({ level: Number(value) as 2 | 3 | 4 }).run()} />
    {tool('Bold (Ctrl+B)', <IconBold size={16} />, state.bold, () => run().toggleBold().run())}
    {tool('Italic (Ctrl+I)', <IconItalic size={16} />, state.italic, () => run().toggleItalic().run())}
    {tool('Code in the text (Ctrl+E)', <IconCode size={16} />, state.code, () => run().toggleCode().run())}
    <Popover opened={linking} onChange={onLinking} position="bottom-start" width={340} trapFocus>
      <Popover.Target>{tool('Link', <IconLink size={16} />, state.link, () => onLinking(!linking))}</Popover.Target>
      <Popover.Dropdown p={6}><LinkPicker editor={editor} onClose={() => onLinking(false)} /></Popover.Dropdown>
    </Popover>
    <i />
    {tool('List', <IconList size={16} />, state.bullets, () => run().toggleBulletList().run())}
    {tool('Numbered list', <IconListNumbers size={16} />, state.numbers, () => run().toggleOrderedList().run())}
    {tool('Quote', <IconBlockquote size={16} />, state.quote, () => run().toggleBlockquote().run())}
    {tool('Code block', <IconBraces size={16} />, state.block, () => run().toggleCodeBlock().run())}
    {tool('Note box', <IconInfoSquareRounded size={16} />, state.note, () => state.note ? run().lift('noteBox').run() : run().wrapIn('noteBox').run())}
    {tool('Table', <IconTable size={16} />, state.table, () => { if (!state.table) run().insertTable({ rows: 3, cols: 3, withHeaderRow: true }).run(); })}
    {tool('Image', <IconPhoto size={16} />, false, onImage)}
    {state.table && <Menu position="bottom-start">
      <Menu.Target><Button size="compact-xs" variant="light">Change table</Button></Menu.Target>
      <Menu.Dropdown>
        <Menu.Item onClick={() => run().addRowAfter().run()}>Add row below</Menu.Item>
        <Menu.Item onClick={() => run().addColumnAfter().run()}>Add column to the right</Menu.Item>
        <Menu.Divider />
        <Menu.Item onClick={() => run().deleteRow().run()}>Remove row</Menu.Item>
        <Menu.Item onClick={() => run().deleteColumn().run()}>Remove column</Menu.Item>
        <Menu.Item color="red" onClick={() => run().deleteTable().run()}>Remove table</Menu.Item>
      </Menu.Dropdown>
    </Menu>}
    {state.note && <>
      <Select aria-label="Kind of note" size="xs" w={100} allowDeselect={false} data={[...NOTE_KINDS]} value={state.noteKind} onChange={(kind) => editor.commands.updateAttributes('noteBox', { kind })} />
      <TextInput aria-label="Title of the note" size="xs" w={160} placeholder="Title (optional)" value={state.noteTitle} onChange={(event) => editor.commands.updateAttributes('noteBox', { title: event.currentTarget.value })} />
    </>}
  </>;
}

/** Finds pages, content and web addresses. */
function LinkPicker({ editor, onClose }: { editor: Editor; onClose: () => void }) {
  const { entries, index, topics } = useDocs();
  const existing = String(editor.getAttributes('link').href ?? '');
  const [query, setQuery] = useState(WEBSITE.test(existing) ? existing : '');
  const link = (href: string, name: string) => {
    const chain = editor.chain().focus().extendMarkRange('link');
    if (editor.state.selection.empty && !existing) chain.insertContent({ type: 'text', text: name, marks: [{ type: 'link', attrs: { href } }] }).run();
    else chain.setLink({ href }).run();
    onClose();
  };
  const text = query.trim().toLowerCase();
  const pages = [...docsTree(entries ?? []).map(({ entry }) => entry), ...REFERENCES];
  const places = [
    ...Object.entries(LINKED_VIEWS).map(([view, label]) => ({ key: `view/${view}`, label: label as string, hint: 'Hermes', href: viewLink(view as LinkedView) })),
    ...topics.flatMap(({ items }) => items).map(({ value, label }) => ({ key: `type/${value}`, label, hint: 'Hermes', href: contentLink(value) }))
  ];
  const hits = [
    ...(WEBSITE.test(query.trim()) ? [{ key: 'web', label: query.trim(), hint: 'Website', href: query.trim() }] : []),
    ...pages.filter(({ title }) => title.toLowerCase().includes(text)).slice(0, 7).map(({ slug, title }) => ({ key: slug, label: title, hint: 'Docs', href: pageLink(slug) })),
    ...(text ? places.filter(({ label }) => label.toLowerCase().includes(text)).slice(0, 5) : []),
    ...(text ? searchIndex(index, query, 7).map((entry) => ({ key: `${entry.type}/${entry.path}`, label: displayNameOf(entry), hint: entry.type, href: contentLink(entry.type, entry.path) })) : [])
  ];
  return (
    <div className="docsLinks">
      <TextInput size="sm" data-autofocus aria-label="Find a target" placeholder="Page, quest, mob… or web address" value={query} onChange={(event) => setQuery(event.currentTarget.value)}
        onKeyDown={(event) => { if (event.key === 'Enter' && hits[0]) { event.preventDefault(); link(hits[0].href, hits[0].label); } }} />
      {hits.map(({ key, label, hint, href }) => <button key={key} type="button" onClick={() => link(href, label)}><span>{label}</span><small>{hint}</small></button>)}
      {hits.length === 0 && <p className="emptyNote">Nothing found.</p>}
      {existing && <button type="button" onClick={() => { editor.chain().focus().extendMarkRange('link').unsetLink().run(); onClose(); }}>Remove link</button>}
    </div>
  );
}
