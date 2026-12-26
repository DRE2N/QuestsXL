import { useEffect, useMemo, useState } from 'react';
import { Autocomplete, Button, Group, Modal, NumberInput, TextInput } from '@mantine/core';
import { IconCurrentLocation } from '@tabler/icons-react';
import type { AssetCatalog, Catalog, ContentItem } from '../../api/types';
import { displayNameOf, folderOf } from '../../model/contentIndex';
import { freeId, idFromName, replaceOwnId, setName } from '../../model/copyContent';
import type { Point } from '../../model/places';
import { starterYaml } from '../../model/starters';
import { TEMPLATES, type Answers, type Question } from '../../model/templates';
import { WIKI, withTitles } from '../../model/wiki';
import { TimedDefenseWizard } from '../events/TimedDefenseWizard';
import { AssetSelect, assetChoices } from '../fields/AssetSelect';
import { useTextLanguage } from '../fields/TranslationField';
import { craftingItems } from '../hephaestus/HephaestusWorkspace';
import { JOIN_FIRST, useInGame } from '../ingame/InGame';

/** Types whose entries share files, with the file that new ones go to. */
const SHARED_FILES: Record<string, string> = { hephaestusJobs: 'jobs.yml', hephaestusVanillaRecipes: 'vanilla_recipes.yml', hephaestusJobRecipes: 'recipes.yml' };
const BLANK = 'blank';
const TIMED_DEFENSE = 'timedDefense';

export type CopySource = { item: ContentItem; yaml: string };

/** Creates a file from nothing, from a template or as a copy of another one. */
export function NewContentDialog({ opened, onClose, type, typeLabel, folder: currentFolder, items, copyOf, assets, catalog, onCreate }: {
  opened: boolean; onClose: () => void; type: string; typeLabel: string; folder: string; items: ContentItem[]; copyOf: CopySource | null; assets: AssetCatalog; catalog: Catalog;
  onCreate: (path: string, yaml: string, next?: string) => void;
}) {
  const [name, setNameText] = useState('');
  const [folder, setFolder] = useState('');
  const [typedId, setTypedId] = useState<string>();
  const [choice, setChoice] = useState(BLANK);
  const [answers, setAnswers] = useState<Answers>({});
  const [place, setPlace] = useState<Point | null>(null);
  const game = useInGame();
  const [language] = useTextLanguage();
  const wiki = type === WIKI;
  useEffect(() => {
    if (!opened) return;
    setNameText(copyOf ? `${displayNameOf(copyOf.item)} (copy)` : '');
    setFolder(copyOf ? folderOf(copyOf.item.path) : currentFolder || SHARED_FILES[type] || '');
    setTypedId(undefined);
    setChoice(BLANK);
    setAnswers({});
    setPlace(null);
  }, [opened, copyOf]);

  const templates = copyOf ? [] : TEMPLATES[type] ?? [];
  const template = templates.find(({ id }) => id === choice);
  const folders = useMemo(() => [...new Set(items.map((item) => folderOf(item.path)).filter(Boolean))].sort(), [items]);
  const ids = useMemo(() => items.map((item) => item.id.split('/').at(-1)!), [items]);
  const wanted = idFromName(copyOf ? name.replace(/\(copy\)/, 'copy') : name);
  const id = typedId ?? (name.trim() ? freeId(wiki ? wanted.toLowerCase() : wanted, ids) : '');
  const cleanFolder = folder.trim().replace(/\\/g, '/').replace(/^\/+|\/+$/g, '');
  const shared = type in SHARED_FILES;
  const path = !id ? '' : shared ? `${cleanFolder || SHARED_FILES[type]}#${id}` : `${cleanFolder ? `${cleanFolder}/` : ''}${id}.yml`;
  const idError = id && !/^[A-Za-z0-9_-]+$/.test(id) ? 'Use only letters, numbers, _ and -.' : ids.some((known) => known.toLowerCase() === id.toLowerCase()) ? 'This ID is taken.' : undefined;
  const folderError = cleanFolder && !/^[A-Za-z0-9 _.\-/]+$/.test(cleanFolder) ? 'Use only letters, numbers, _ and -.' : shared && cleanFolder && !/\.ya?ml$/i.test(cleanFolder) ? 'This needs a file name that ends with .yml.' : undefined;
  const answer = (question: Question) => answers[question.id] ?? question.value ?? '';
  const open = template?.questions.some((question) => !question.optional && answer(question) === '');

  const create = () => {
    const german = /\(copy\)$/.test(name.trim()) ? name.trim().replace(/\(copy\)$/, '(Kopie)') : name.trim();
    if (wiki) {
      onCreate(path, copyOf ? withTitles(copyOf.yaml, { en: name.trim(), de: german }) : withTitles(starterYaml(type, path, catalog), { [language]: name.trim() }));
    } else if (copyOf) {
      onCreate(path, setName(replaceOwnId(copyOf.yaml, copyOf.item.id.split('/').at(-1)!, id), name.trim(), german));
    } else if (template) {
      onCreate(path, template.build(id, name.trim(), Object.fromEntries(template.questions.map((question) => [question.id, answer(question)])), place), template.next);
    } else {
      onCreate(path, setName(starterYaml(type, path, catalog), name.trim()));
    }
  };
  const choices = [{ id: BLANK, label: 'Empty', description: 'Start with nothing.' }, ...templates, ...(type === 'events' ? [{ id: TIMED_DEFENSE, label: 'Timed defense', description: 'Planned waves until a deadline.' }] : [])];
  const timed = choice === TIMED_DEFENSE;
  return (
    <Modal opened={opened} onClose={onClose} title={copyOf ? `Copy ${displayNameOf(copyOf.item)}` : `New: ${typeLabel}`} size={timed ? 'xl' : 'lg'}>
      <form className="newContent" onSubmit={(event) => { event.preventDefault(); if (path && !idError && !folderError && !open && !timed) create(); }}>
        {templates.length > 0 && <div className="templateCards" role="radiogroup" aria-label="Start with">
          {choices.map(({ id: option, label, description }) => (
            <button key={option} type="button" role="radio" aria-checked={choice === option} onClick={() => { setChoice(option); setAnswers({}); }}><strong>{label}</strong><span>{description}</span></button>
          ))}
        </div>}
        <TextInput label={wiki ? 'Title' : 'Name'} data-autofocus value={name} onChange={(event) => setNameText(event.currentTarget.value)} />
        <div className="fieldRow" style={{ gridTemplateColumns: wiki ? '1fr' : '1fr 1fr' }}>
          {!wiki && <Autocomplete label={shared ? 'File' : 'Folder'} placeholder={shared ? SHARED_FILES[type] : 'None'} data={folders} value={folder} onChange={setFolder} error={folderError} />}
          <TextInput label="ID" description="Other content refers to it by this." value={id} error={idError} onChange={(event) => setTypedId(event.currentTarget.value || undefined)} />
        </div>
        {template && <div className="fieldRow" style={{ gridTemplateColumns: '1fr 1fr' }}>
          {template.questions.map((question) => {
            const set = (value: string | number) => setAnswers((current) => ({ ...current, [question.id]: value }));
            if (question.kind === 'number') return <NumberInput key={question.id} label={question.label} min={1} value={answer(question)} onChange={set} />;
            const options = question.kind === 'mob' ? assetChoices(assets.mobs) : question.kind === 'dialogue' ? assetChoices(assets.dialogues) : craftingItems(assets);
            return <AssetSelect key={question.id} label={question.label} placeholder={question.optional ? 'None' : 'Choose'} choices={options} value={answer(question)} disabled={false} onChange={set} />;
          })}
        </div>}
        {template?.place && <Group gap="sm">
          <Button variant="light" leftSection={<IconCurrentLocation size={16} />} disabled={!game.online} title={game.online ? undefined : JOIN_FIRST} onClick={() => void game.position().then((position) => position && setPlace(position))}>Put it where I stand</Button>
          <span className="templatePlace">{place ? `${place.world}: ${Math.round(place.x)}, ${Math.round(place.y)}, ${Math.round(place.z)}` : 'You can also choose the place later.'}</span>
        </Group>}
        {timed
          ? <TimedDefenseWizard assets={assets} path={path} pathError={idError ?? folderError} onCreate={(yaml) => onCreate(path, yaml)} />
          : <Group justify="flex-end"><Button variant="subtle" onClick={onClose}>Cancel</Button><Button type="submit" disabled={!path || Boolean(idError || folderError || open)}>{copyOf ? 'Create copy' : 'Create'}</Button></Group>}
      </form>
    </Modal>
  );
}
