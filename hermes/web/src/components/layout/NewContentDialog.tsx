import { Fragment, useEffect, useMemo, useState } from 'react';
import { Autocomplete, Button, Group, Modal, NumberInput, Select, TextInput } from '@mantine/core';
import { IconCurrentLocation, IconPointer } from '@tabler/icons-react';
import type { AssetCatalog, Catalog, ContentItem } from '../../api/types';
import { displayNameOf, folderOf } from '../../model/contentIndex';
import { freeId, idFromName, replaceOwnId, setName } from '../../model/copyContent';
import { starterYaml } from '../../model/starters';
import { attributeLabel } from '../../lib/statCurve';
import { TEMPLATES, type Answers, type Places, type Question, type TemplatePlace } from '../../model/templates';
import { WIKI, withTitles } from '../../model/wiki';
import { TimedDefenseWizard } from '../events/TimedDefenseWizard';
import { AssetSelect, assetChoices, type Choice } from '../fields/AssetSelect';
import { useTextLanguage } from '../fields/TranslationField';
import { craftingItems } from '../hephaestus/HephaestusWorkspace';
import { JOIN_FIRST, useInGame } from '../ingame/InGame';

/** Types whose entries share files, with the file that new ones go to. */
const SHARED_FILES: Record<string, string> = { hephaestusJobs: 'jobs.yml', hephaestusVanillaRecipes: 'vanilla_recipes.yml', hephaestusJobRecipes: 'recipes.yml' };
const BLANK = 'blank';
const TIMED_DEFENSE = 'timedDefense';
/** Items are found by their ID in lower case, and all buildings have one. */
const LOWER_CASE = [WIKI, 'hephaestusItems', 'factionsBuildings'];

/** Chooses a place in the game. */
function PlaceRow({ place, chosen, onChoose }: { place: TemplatePlace; chosen: Places[string]; onChoose: (point: Places[string]) => void }) {
  const game = useInGame();
  const [waiting, setWaiting] = useState(false);
  const choose = async (ask: () => Promise<Places[string] | null>) => {
    setWaiting(true);
    try {
      const point = await ask();
      if (point) onChoose(point);
    } finally {
      setWaiting(false);
    }
  };
  const button = { size: 'xs', variant: 'light', disabled: !game.online || waiting, title: game.online ? undefined : JOIN_FIRST } as const;
  return (
    <Group gap="sm">
      <strong>{place.label}</strong>
      {place.block && <Button {...button} leftSection={<IconPointer size={15} />} onClick={() => void choose(game.pick)}>Click a block</Button>}
      {!place.block && <Button {...button} leftSection={<IconCurrentLocation size={15} />} onClick={() => void choose(game.position)}>Where I stand</Button>}
      <span className="templatePlace">{chosen ? `${chosen.world}: ${Math.floor(chosen.x)}, ${Math.floor(chosen.y)}, ${Math.floor(chosen.z)}` : waiting && place.block ? 'Click the block in the game now.' : 'Not chosen'}</span>
    </Group>
  );
}

function choicesFor(kind: Question['kind'], assets: AssetCatalog): Choice[] {
  if (kind === 'mob') return assetChoices(assets.mobs);
  if (kind === 'dialogue') return assetChoices(assets.dialogues);
  if (kind === 'quest') return assetChoices(assets.quests);
  if (kind === 'upgrade') return assetChoices(assets.hephaestusUpgrades);
  if (kind === 'entity') return assetChoices(assets.entityTypes).map(({ value, label }) => ({ value: value.replace('minecraft:', ''), label }));
  if (kind === 'spell') return assetChoices(assets.spellbookSpells);
  if (kind === 'shop') return assetChoices(assets.hephaestusShops);
  if (kind === 'building') return assetChoices(assets.factionsBuildings);
  if (kind === 'resource') return assetChoices(assets.factionsResources);
  if (kind === 'population') return assetChoices(assets.factionsPopulationLevels);
  if (kind === 'block') return assetChoices((assets.blocks ?? []).filter(({ id }) => id.startsWith('minecraft:')));
  if (kind === 'stat') return (assets.attributes ?? []).map(({ id }) => ({ value: id.replace('minecraft:', ''), label: attributeLabel(id) }));
  return craftingItems(assets);
}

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
  const [places, setPlaces] = useState<Places>({});
  const [language] = useTextLanguage();
  const wiki = type === WIKI;
  useEffect(() => {
    if (!opened) return;
    setNameText(copyOf ? `${displayNameOf(copyOf.item)} (copy)` : '');
    setFolder(copyOf ? folderOf(copyOf.item.path) : currentFolder || SHARED_FILES[type] || '');
    setTypedId(undefined);
    setChoice(BLANK);
    setAnswers({});
    setPlaces({});
  }, [opened, copyOf]);

  const templates = copyOf ? [] : TEMPLATES[type] ?? [];
  const template = templates.find(({ id }) => id === choice);
  const folders = useMemo(() => [...new Set(items.map((item) => folderOf(item.path)).filter(Boolean))].sort(), [items]);
  const ids = useMemo(() => items.map((item) => item.id.split('/').at(-1)!), [items]);
  const wanted = idFromName(copyOf ? name.replace(/\(copy\)/, 'copy') : name);
  const id = typedId ?? (name.trim() ? freeId(LOWER_CASE.includes(type) ? wanted.toLowerCase() : wanted, ids) : '');
  const cleanFolder = folder.trim().replace(/\\/g, '/').replace(/^\/+|\/+$/g, '');
  const shared = type in SHARED_FILES;
  const path = !id ? '' : shared ? `${cleanFolder || SHARED_FILES[type]}#${id}` : `${cleanFolder ? `${cleanFolder}/` : ''}${id}.yml`;
  const idError = id && !/^[A-Za-z0-9_-]+$/.test(id) ? 'Use only letters, numbers, _ and -.' : type === 'hephaestusItems' && id !== id.toLowerCase() ? 'Items need an ID in lower case.' : ids.some((known) => known.toLowerCase() === id.toLowerCase()) ? 'This ID is taken.' : undefined;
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
      onCreate(path, template.build(id, name.trim(), Object.fromEntries(template.questions.map((question) => [question.id, answer(question)])), places), template.next);
    } else {
      onCreate(path, setName(starterYaml(type, path, catalog), name.trim()));
    }
  };
  const choices = [{ id: BLANK, label: 'Empty', description: 'Start with nothing.' }, ...templates, ...(type === 'events' ? [{ id: TIMED_DEFENSE, label: 'Timed defense', description: 'Planned waves until a deadline.' }] : [])] as Array<{ id: string; label: string; description: string; group?: string }>;
  const groups = [...new Set(choices.map(({ group }) => group))];
  const timed = choice === TIMED_DEFENSE;
  return (
    <Modal opened={opened} onClose={onClose} title={copyOf ? `Copy ${displayNameOf(copyOf.item)}` : `New: ${typeLabel}`} size={timed || choices.length > 6 ? 'xl' : 'lg'}>
      <form className="newContent" onSubmit={(event) => { event.preventDefault(); if (path && !idError && !folderError && !open && !timed) create(); }}>
        {templates.length > 0 && <div className="templateCards" role="radiogroup" aria-label="Start with">
          {groups.map((group) => <Fragment key={group ?? ''}>
            {group && <h3>{group}</h3>}
            {choices.filter((option) => option.group === group).map(({ id: option, label, description }) => (
              <button key={option} type="button" role="radio" aria-checked={choice === option} onClick={() => { setChoice(option); setAnswers({}); setPlaces({}); }}><strong>{label}</strong><span>{description}</span></button>
            ))}
          </Fragment>)}
        </div>}
        <TextInput label={wiki ? 'Title' : 'Name'} data-autofocus value={name} onChange={(event) => setNameText(event.currentTarget.value)} />
        <div className="fieldRow" style={{ gridTemplateColumns: wiki ? '1fr' : '1fr 1fr' }}>
          {!wiki && <Autocomplete label={shared ? 'File' : 'Folder'} placeholder={shared ? SHARED_FILES[type] : 'None'} data={folders} value={folder} onChange={setFolder} error={folderError} />}
          <TextInput label="ID" description="Other content refers to it by this." value={id} error={idError} onChange={(event) => setTypedId(event.currentTarget.value || undefined)} />
        </div>
        {template && <div className="fieldRow" style={{ gridTemplateColumns: '1fr 1fr' }}>
          {template.questions.map((question) => {
            const set = (value: string | number) => setAnswers((current) => ({ ...current, [question.id]: value }));
            if (question.kind === 'number') return <NumberInput key={question.id} label={question.label} min={question.min ?? 1} value={answer(question)} onChange={set} />;
            if (question.kind === 'text') return <TextInput key={question.id} label={question.label} placeholder={question.optional ? 'Optional' : undefined} value={answer(question)} onChange={(event) => set(event.currentTarget.value)} />;
            if (question.kind === 'choice') return <Select key={question.id} label={question.label} allowDeselect={false} data={question.options} value={String(answer(question))} onChange={(value) => value && set(value)} />;
            return <AssetSelect key={question.id} label={question.label} placeholder={question.optional ? 'None' : 'Choose'} choices={choicesFor(question.kind, assets)} value={answer(question)} disabled={false} onChange={set} />;
          })}
        </div>}
        {template?.places && <div className="templatePlaces">
          {template.places.map((wantedPlace) => <PlaceRow key={wantedPlace.id} place={wantedPlace} chosen={places[wantedPlace.id]} onChoose={(point) => setPlaces((current) => ({ ...current, [wantedPlace.id]: point }))} />)}
          <span className="templatePlace">You can also choose places later.</span>
        </div>}
        {timed
          ? <TimedDefenseWizard assets={assets} path={path} pathError={idError ?? folderError} onCreate={(yaml) => onCreate(path, yaml)} />
          : <Group justify="flex-end"><Button variant="subtle" onClick={onClose}>Cancel</Button><Button type="submit" disabled={!path || Boolean(idError || folderError || open)}>{copyOf ? 'Create copy' : 'Create'}</Button></Group>}
      </form>
    </Modal>
  );
}
