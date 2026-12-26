import { useEffect, useMemo, useRef, useState, type KeyboardEvent, type ReactNode } from 'react';
import { Button, Checkbox, Select, TextInput } from '@mantine/core';
import { IconBold, IconHeading, IconLink, IconList, IconUser } from '@tabler/icons-react';
import type { Language } from '../../lib/translations';
import { freeId, idFromName } from '../../model/copyContent';
import { WIKI, articleOptions, continueList, joinTitle, linkTo, linkedArticles, mentions, parseMarkdown, readArticle, searchArticles, splitTitle, typedLink, withTitles, writeArticle, type Article, type ArticleOption, type Inline } from '../../model/wiki';
import { RawYamlEditor } from '../fields/RawYamlEditor';
import { LanguageSwitch, useTextLanguage } from '../fields/TranslationField';
import type { WorkspaceProps } from '../workspaces';
import { caretPosition, typeInto } from './caret';
import './wiki.css';

const LABELS: Record<Language, string> = { en: 'English', de: 'German' };
const WEBSITE = /^https?:\/\/\S+$/;
const MAX_SHOWN = 8;
const MAX_MENTIONS = 4;

/** Editor for the articles of the wiki. One language is shown at a time. */
export function WikiWorkspace({ selectedPath, yaml, disabled, files = [], contentAccess, onYamlChange, onOpenPath }: WorkspaceProps) {
  const [language] = useTextLanguage();
  const [side, setSide] = useState<'preview' | 'other'>('preview');
  const article = useMemo(() => readArticle(yaml), [yaml]);
  const options = useMemo(() => articleOptions(files, language), [files, language]);
  const ownId = selectedPath.replace(/\.ya?ml$/i, '').toLowerCase();
  const other = language === 'en' ? 'de' : 'en';
  const { title, body } = splitTitle(article[language]);
  const translated = splitTitle(article[other]);
  const known = useMemo(() => new Set([ownId, ...options.map(({ id }) => id)]), [options, ownId]);

  if (!selectedPath) return <div className="editorFrame"><p className="emptyNote">There are no articles yet. “New content” starts one.</p></div>;
  if (article.error) return <div className="editorFrame"><ul className="editorProblems"><li>This article has a mistake that must be fixed here first: {article.error}</li></ul><RawYamlEditor value={yaml} disabled={disabled} onChange={onYamlChange} /></div>;

  const change = (fields: Partial<Article>) => {
    const { error, ...current } = article;
    onYamlChange(writeArticle({ ...current, ...fields }));
  };
  const write = (nextTitle: string, nextBody: string) => change({ [language]: joinTitle(nextTitle, nextBody) });
  /** Starts another article without leaving this one. */
  const create = contentAccess?.create && ((name: string) => {
    const id = freeId(idFromName(name).toLowerCase() || 'article', known);
    contentAccess.create!(WIKI, `${id}.yml`, withTitles(writeArticle({ parent: '', first: false, en: '', de: '' }), { [language]: name }));
    return id;
  });
  const open = (id: string) => {
    const file = files.find((item) => item.id.toLowerCase() === id);
    if (file) void onOpenPath?.(file.path);
  };
  const missing = !article.en.trim() && article.de.trim() ? 'en' : !article.de.trim() && article.en.trim() ? 'de' : undefined;
  const broken = [...new Set(linkedArticles(body))].filter((id) => !known.has(id));
  const parents = options.filter(({ id }) => id !== ownId).map(({ id, title: label }) => ({ value: id, label }));
  const parent = article.parent.toLowerCase();
  if (parent && !known.has(parent)) parents.push({ value: parent, label: `${article.parent} (missing)` });

  return (
    <div className="editorFrame wikiEditor">
      <div className="wikiHead">
        <TextInput className="wikiTitle" aria-label={`Title, ${LABELS[language]}`} placeholder={translated.title || 'Title'} value={title} disabled={disabled}
          error={body.trim() && !title.trim() ? 'The article needs a title.' : undefined} onChange={(event) => write(event.currentTarget.value, body)} />
        <LanguageSwitch missing={missing} />
      </div>
      <div className="wikiPlace">
        <Select label="Belongs to" description="Players find it at the end of that article. Without one it is listed in the contents." searchable clearable placeholder="Contents" nothingFoundMessage="Nothing found"
          data={parents} value={parent || null} disabled={disabled} onChange={(value) => change({ parent: value ?? '' })} />
        <Checkbox label="List it first" description="Lists are sorted by title. This one goes on top." checked={article.first} disabled={disabled} onChange={(event) => change({ first: event.currentTarget.checked })} />
      </div>
      <div className="wikiColumns">
        <div className="wikiWriting">
          {missing === language && !disabled && <div className="wikiStart">
            <span>There is no {LABELS[language]} text yet.</span>
            <Button size="compact-sm" variant="light" onClick={() => { change({ [language]: article[other] }); setSide('other'); }}>Start from the {LABELS[other]} text</Button>
          </div>}
          <MarkdownField key={`${selectedPath}:${language}`} label={`Text, ${LABELS[language]}`} value={body} disabled={disabled} options={options.filter(({ id }) => id !== ownId)} onChange={(text) => write(title, text)} onCreate={create} ownId={ownId} />
          {broken.length > 0 && <p className="wikiNote">Links to articles that do not exist: {broken.join(', ')}</p>}
        </div>
        <div className="wikiSide">
          <div className="languageSwitch" role="group" aria-label="Beside the text">
            <button type="button" aria-pressed={side === 'preview'} onClick={() => setSide('preview')}>Preview</button>
            <button type="button" aria-pressed={side === 'other'} onClick={() => setSide('other')}>{LABELS[other]}</button>
          </div>
          {side === 'preview' ? <Preview title={title} body={body} known={known} onOpen={open} /> : <Preview title={translated.title} body={translated.body} known={known} onOpen={open} />}
        </div>
      </div>
    </div>
  );
}

type Picker = { start: number; end: number; query: string; typed: boolean; left: number; top: number };

function MarkdownField({ label, value, disabled, options, ownId, onChange, onCreate }: {
  label: string; value: string; disabled: boolean; options: ArticleOption[]; ownId: string; onChange: (value: string) => void; onCreate?: (title: string) => string;
}) {
  const field = useRef<HTMLTextAreaElement>(null);
  const [picker, setPicker] = useState<Picker>();
  const [active, setActive] = useState(0);
  /** Where a link was turned down with Escape. */
  const refused = useRef(-1);
  const suggestions = useMemo(() => disabled ? [] : mentions(value, options, ownId).slice(0, MAX_MENTIONS), [value, options, ownId, disabled]);
  useEffect(() => setActive(0), [picker?.query, picker?.start]);

  const place = (start: number, end: number, query: string, typed: boolean) => {
    const { left, top, line } = caretPosition(field.current!, start);
    setPicker({ start, end, query, typed, left: Math.max(0, Math.min(left, field.current!.clientWidth - 300)), top: top + line + 4 });
  };
  /** Shows the articles while `[[` is in front of the cursor. */
  const follow = () => {
    const { value: text, selectionStart, selectionEnd } = field.current!;
    const link = selectionStart === selectionEnd ? typedLink(text, selectionStart) : undefined;
    if (link && link.start !== refused.current && !disabled) place(link.start, selectionStart, link.query, true);
    else setPicker(undefined);
    if (!link) refused.current = -1;
  };
  const close = () => {
    if (picker?.typed) refused.current = picker.start;
    setPicker(undefined);
    field.current?.focus();
  };
  const insert = (target: string, name: string) => {
    if (!picker) return;
    const selected = picker.typed ? '' : value.slice(picker.start, picker.end);
    typeInto(field.current!, picker.start, picker.end, linkTo(selected || name, target));
    setPicker(undefined);
  };

  const query = picker?.query.trim() ?? '';
  const website = WEBSITE.test(query);
  const found = picker ? searchArticles(options, query).slice(0, MAX_SHOWN) : [];
  const choices: Array<{ key: string; label: ReactNode; hint?: string; pick: () => void }> = !picker ? [] : [
    ...(website ? [{ key: 'website', label: `Website: ${query}`, pick: () => insert(query, query.replace(/^https?:\/\/(www\.)?/, '')) }] : []),
    ...found.map(({ id, title }) => ({ key: id, label: title, hint: id, pick: () => insert(`wiki:${id}`, title) })),
    ...(onCreate && !website && query && !options.some(({ title }) => title.toLowerCase() === query.toLowerCase())
      ? [{ key: 'new', label: <>New article <b>{query}</b></>, pick: () => insert(`wiki:${onCreate(query)}`, query) }] : [])
  ];
  /** @return whether the list used the key */
  const choose = (event: KeyboardEvent) => {
    if (!picker) return false;
    if (event.key === 'Escape') close();
    else if (event.key === 'ArrowDown' && choices.length) setActive((active + 1) % choices.length);
    else if (event.key === 'ArrowUp' && choices.length) setActive((active + choices.length - 1) % choices.length);
    else if ((event.key === 'Enter' && !event.ctrlKey && !event.metaKey || event.key === 'Tab') && choices[active]) choices[active].pick();
    else return false;
    event.preventDefault();
    event.stopPropagation();
    return true;
  };

  /** Without the spaces around it. A double click on a word selects the space after it as well. */
  const selection = () => {
    const { selectionStart, selectionEnd } = field.current!;
    const selected = value.slice(selectionStart, selectionEnd);
    if (!selected.trim()) return { start: selectionStart, end: selectionEnd };
    return { start: selectionEnd - selected.trimStart().length, end: selectionStart + selected.trimEnd().length };
  };
  const bold = () => {
    const { start, end } = selection();
    const selected = value.slice(start, end);
    if (selected.length > 4 && selected.startsWith('**') && selected.endsWith('**')) typeInto(field.current!, start, end, selected.slice(2, -2));
    else {
      typeInto(field.current!, start, end, `**${selected}**`);
      field.current!.setSelectionRange(start + 2, start + 2 + selected.length);
    }
  };
  /** Puts the mark in front of every selected line, or removes it if they all have it. */
  const mark = (prefix: string) => {
    const { selectionStart, selectionEnd } = field.current!;
    const start = value.lastIndexOf('\n', selectionStart - 1) + 1;
    const lineEnd = value.indexOf('\n', Math.max(selectionStart, selectionEnd - (value[selectionEnd - 1] === '\n' ? 1 : 0)));
    const end = lineEnd < 0 ? value.length : lineEnd;
    const lines = value.slice(start, end).split('\n');
    const marked = lines.every((line) => !line.trim() || line.startsWith(prefix));
    const empty = lines.length === 1 && !lines[0];
    const next = lines.map((line) => !line.trim() && !empty ? line : marked && !empty ? line.slice(prefix.length) : prefix + line.replace(/^(#{1,6}|[-*]) /, '')).join('\n');
    typeInto(field.current!, start, end, next);
  };
  const askLink = () => {
    const { start, end } = selection();
    place(start, end, value.slice(start, end).replace(/\s+/g, ' ').trim(), false);
  };
  const onKeyDown = (event: KeyboardEvent<HTMLTextAreaElement>) => {
    if (choose(event)) return;
    if ((event.ctrlKey || event.metaKey) && event.key.toLowerCase() === 'b') {
      event.preventDefault();
      bold();
    } else if (event.key === 'Enter' && !event.shiftKey && !event.ctrlKey && !event.metaKey && event.currentTarget.selectionStart === event.currentTarget.selectionEnd) {
      const next = continueList(value, event.currentTarget.selectionStart);
      if (!next) return;
      event.preventDefault();
      typeInto(event.currentTarget, next.start, next.end, next.insert);
    }
  };
  // The buttons must not take the selection away from the text.
  const tool = (text: string, icon: ReactNode, run: () => void, name?: string) => <button type="button" title={text} aria-label={text} disabled={disabled} onMouseDown={(event) => event.preventDefault()} onClick={run}>{icon}{name}</button>;

  return (
    <div className="wikiField">
      <div className="wikiTools" role="toolbar" aria-label="Formatting">
        {tool('Link to an article. Typing [[ does the same.', <IconLink size={16} />, askLink, 'Link')}
        {tool('Bold (Ctrl+B)', <IconBold size={16} />, bold)}
        {tool('Heading', <IconHeading size={16} />, () => mark('## '))}
        {tool('List', <IconList size={16} />, () => mark('- '))}
        {tool('Name of the player who reads it', <IconUser size={16} />, () => typeInto(field.current!, field.current!.selectionStart, field.current!.selectionEnd, '{{player}}'))}
      </div>
      <div className="wikiText">
        <textarea ref={field} aria-label={label} value={value} readOnly={disabled} placeholder="Write here. Type [[ to link another article." spellCheck
          onChange={(event) => { onChange(event.currentTarget.value); follow(); }} onKeyDown={onKeyDown} onClick={follow} onScroll={() => picker?.typed && follow()}
          onKeyUp={(event) => { if (['ArrowLeft', 'ArrowRight', 'Home', 'End'].includes(event.key)) follow(); }} onBlur={() => picker?.typed && setPicker(undefined)} />
        {picker && <div className="wikiPicker" style={{ left: picker.left, top: picker.top }} onBlur={(event) => { if (!event.currentTarget.contains(event.relatedTarget)) setPicker(undefined); }}>
          {!picker.typed && <TextInput size="sm" autoFocus aria-label="Find an article" placeholder="Article or web address" value={picker.query} onFocus={(event) => event.currentTarget.select()}
            onChange={(event) => setPicker({ ...picker, query: event.currentTarget.value })} onKeyDown={choose} />}
          <div role="listbox" aria-label="Articles">
            {choices.map(({ key, label: text, hint, pick }, index) => (
              <button key={key} type="button" role="option" aria-selected={index === active} onMouseDown={(event) => event.preventDefault()} onMouseEnter={() => setActive(index)} onClick={pick}><span>{text}</span>{hint && <small>{hint}</small>}</button>
            ))}
            {choices.length === 0 && <p className="emptyNote">No article found.</p>}
          </div>
        </div>}
      </div>
      {suggestions.length > 0 && <div className="wikiMentions"><span>Mentioned without a link:</span>
        {suggestions.map(({ option, start, end }) => <button key={option.id} type="button" title="Turn it into a link" onClick={() => typeInto(field.current!, start, end, linkTo(value.slice(start, end), `wiki:${option.id}`))}><IconLink size={13} />{option.title}</button>)}
      </div>}
    </div>
  );
}

/** The article like in the game, where links can be followed as well. */
function Preview({ title, body, known, onOpen }: { title: string; body: string; known: Set<string>; onOpen: (id: string) => void }) {
  const blocks = useMemo(() => parseMarkdown(body), [body]);
  const inline = (part: Inline, index: number) => {
    const text = part.text.replaceAll('{{player}}', 'Player');
    const content = part.bold ? <b key={index}>{text}</b> : text;
    if (!part.target) return content;
    if (/^https?:\/\//.test(part.target)) return <a key={index} href={part.target} target="_blank" rel="noreferrer">{content}</a>;
    const id = part.target.replace(/^wiki:/, '').toLowerCase();
    if (!part.target.startsWith('wiki:') || !known.has(id)) return <span key={index} className="broken" title="This link leads nowhere">{content}</span>;
    return <button key={index} type="button" title="Open this article" onClick={() => onOpen(id)}>{content}</button>;
  };
  return (
    <article className="wikiPreview">
      <h2>{title || 'No title'}</h2>
      {blocks.length === 0 && <p className="emptyNote">There is no text yet.</p>}
      {blocks.map(({ kind, marker, parts }, index) => <p key={index} className={kind}>{marker && <i>{marker}</i>}<span>{parts.map(inline)}</span></p>)}
    </article>
  );
}
