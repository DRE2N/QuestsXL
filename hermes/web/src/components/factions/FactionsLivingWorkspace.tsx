import { useMemo, useState } from 'react';
import { Button, NumberInput, Switch, TagsInput, TextInput } from '@mantine/core';
import { asRecord, omit } from '../../lib/values';
import { AddButton, Advanced, Card, EditorFrame, EmptyNote, RemoveButton, useYamlForm, type FieldChange } from '../editor/EditorFrame';
import { AssetMultiSelect, AssetSelect, assetChoices, type Choice } from '../fields/AssetSelect';
import { PlainTranslationField } from '../fields/TranslationField';
import type { WorkspaceProps } from '../workspaces';
import '../ariadne/ariadne.css';
import { LIVING_FIELDS, livingProblems, type NumberField } from './living';

/** What the server uses for files from before there was a shared contract. */
const HOTSPOT = { enabled: true, everyMinutes: 60, arrivalMinutes: 10, openMinutes: 35, bonus: 0.5 };

type Props = { data: Record<string, any>; disabled: boolean; update: FieldChange };

/** Editor for living/living.yml: regions nobody can claim, their contracts and leaders. */
export function FactionsLivingWorkspace({ selectedPath, yaml, assets, disabled, onYamlChange }: WorkspaceProps) {
  const { data, error, update } = useYamlForm(yaml, onYamlChange);
  const problems = useMemo(() => livingProblems(data), [data]);
  const props = { data, disabled, update };
  const mobs = useMemo(() => assetChoices(assets.mobs), [assets.mobs]);
  return (
    <EditorFrame title="Living regions" path={selectedPath} yaml={yaml} disabled={disabled} error={error} onYamlChange={onYamlChange} sections={[
      { id: 'regions', label: 'Regions', problems: problems.regions, render: () => <>
        <Card title="Active regions" hint="How many regions of each alliance enemies try to take over. Players cannot claim these regions.">
          <Switch label="Living regions" checked={data.enabled === true} disabled={disabled} onChange={(event) => update('enabled', event.currentTarget.checked)} />
          <Numbers {...props} section="activeRegions" />
        </Card>
        <Card title="Threat" hint="From 0 to 100: calm, from 25 uneasy, from 50 threatened, from 75 occupied."><Numbers {...props} section="threat" /></Card>
        <Card title="Influence" hint="The shares of the alliances in a region are 100 together."><Numbers {...props} section="influence" /></Card>
      </> },
      { id: 'incidents', label: 'Incidents', problems: problems.incidents, render: () => <Card title="Incidents" hint="What happens is in Incidents, under QXL.">
        <Numbers {...props} section="incidents" />
        <AssetMultiSelect label="Mobs that need help" hint="For rescues and escorts." choices={mobs} value={data.friends} disabled={disabled} onChange={(next) => update('friends', next)} />
      </Card> },
      { id: 'contracts', label: 'Contracts', problems: problems.contracts, render: () => <>
        <Card title="Contracts">
          <Switch label="Contract boards" checked={data.contracts?.enabled === true} disabled={disabled} onChange={(event) => update('contracts.enabled', event.currentTarget.checked)} />
          <Numbers {...props} section="contracts" />
        </Card>
        <Card title="Shared contract" hint="One contract that all alliances have at the same time, so that players meet there. It is announced to everyone.">
          <Switch label="Shared contract" checked={data.hotspot === undefined || data.hotspot?.enabled === true} disabled={disabled} onChange={(event) => update('hotspot', { ...HOTSPOT, ...asRecord(data.hotspot), enabled: event.currentTarget.checked })} />
          {data.hotspot?.enabled === true && <Numbers {...props} section="hotspot" />}
        </Card>
        <Pay {...props} items={assetChoices(assets.items)} />
      </> },
      { id: 'leaders', label: 'Leaders', problems: problems.leaders, render: () => <Card title="Leaders" hint="Named enemies that gather in threatened regions. Their names are in Enemies.">
        <Numbers {...props} section="leaders" />
        <AssetSelect label="Final event" opens="events" hint="Starts when a leader who stays occupies a region. Empty for none." choices={assetChoices(assets.events)} value={data.leaders?.finaleEvent} disabled={disabled} onChange={(next) => update('leaders.finaleEvent', next)} />
      </Card> },
      { id: 'enemies', label: 'Enemies', problems: problems.enemies, render: () => <Enemies {...props} mobs={mobs} /> }
    ]} />
  );
}

function Numbers({ section, data, disabled, update }: Props & { section: string }) {
  const values = asRecord(data[section]);
  const show = ({ key, label, hint, min, max, whole, share }: NumberField) => {
    const factor = share ? 100 : 1;
    return <NumberInput key={key} label={label} description={hint} inputWrapperOrder={['label', 'input', 'description']} suffix={share ? ' %' : undefined} min={min * factor} max={max * factor} allowDecimal={!whole} disabled={disabled}
      value={values[key] == null ? '' : Math.round(Number(values[key]) * factor * 1000) / 1000} onChange={(next) => next !== '' && update(`${section}.${key}`, Math.round(Number(next) * 1000) / 1000 / factor)} />;
  };
  const rare = LIVING_FIELDS[section].filter(({ advanced }) => advanced);
  return <>
    <div className="fieldRow">{LIVING_FIELDS[section].filter(({ advanced }) => !advanced).map(show)}</div>
    {rare.length > 0 && <Advanced><div className="fieldRow">{rare.map(show)}</div></Advanced>}
  </>;
}

function Pay({ data, disabled, update, items }: Props & { items: Choice[] }) {
  const bands: Array<Record<string, any>> = Array.isArray(data.contracts?.bands) ? data.contracts.bands.map(asRecord) : [];
  const change = (index: number, fields: Record<string, unknown>) => update('contracts.bands', bands.map((band, at) => at === index ? { ...band, ...fields } : band));
  const number = (band: Record<string, any>, index: number, key: string, label: string) => <NumberInput label={label} min={0} allowDecimal={false} value={Number(band[key] ?? 0)} disabled={disabled} onChange={(next) => next !== '' && change(index, { [key]: Number(next) })} />;
  const last = Number(bands.at(-1)?.to ?? 0);
  return (
    <Card title="Pay by level" hint="Everyone sees the same contracts and is paid by their own level.">
      {bands.map((band, index) => {
        const paid = Object.entries(asRecord(band.items));
        const write = (next: Array<[string, unknown]>) => change(index, { items: Object.fromEntries(next) });
        return <div key={index} className="listBox">
          <div className="listRow">
            {number(band, index, 'from', 'From level')}{number(band, index, 'to', 'To level')}{number(band, index, 'xp', '% of a level')}{number(band, index, 'supplies', 'Repair supplies')}
            <RemoveButton label="Remove range" disabled={disabled} onClick={() => update('contracts.bands', bands.filter((_, at) => at !== index))} />
          </div>
          {paid.map(([id, amount], at) => <div key={at} className="listRow">
            <AssetSelect label="Item" hideLabel choices={items} value={id} disabled={disabled} onChange={(next) => (next === id || !paid.some(([other]) => other === next)) && write(paid.map((entry, row) => row === at ? [next, amount] : entry))} />
            <NumberInput className="narrow" aria-label="Amount" min={1} allowDecimal={false} value={Number(amount)} disabled={disabled} onChange={(next) => next !== '' && write(paid.map((entry, row) => row === at ? [id, Number(next)] : entry))} />
            <RemoveButton label="Remove item" disabled={disabled} onClick={() => write(paid.filter((_, row) => row !== at))} />
          </div>)}
          {!paid.some(([id]) => !id) && <AddButton disabled={disabled} onClick={() => write([...paid, ['', 1]])}>Item</AddButton>}
        </div>;
      })}
      <AddButton disabled={disabled} onClick={() => update('contracts.bands', [...bands, { from: last + 1, to: last + 5, xp: 3, supplies: 1, items: {} }])}>Range of levels</AddButton>
    </Card>
  );
}

function Enemies({ data, disabled, update, mobs }: Props & { mobs: Choice[] }) {
  const themes = asRecord(data.themes);
  const [added, setAdded] = useState('');
  const change = (id: string, fields: Record<string, unknown>) => update('themes', { ...themes, [id]: { ...asRecord(themes[id]), ...fields } });
  return <>
    {Object.keys(themes).length === 0 && <EmptyNote>There are no enemies yet.</EmptyNote>}
    {Object.entries(themes).map(([id, value]) => {
      const theme = asRecord(value);
      const epithets: Array<Record<string, any>> = Array.isArray(theme.epithets) ? theme.epithets.map(asRecord) : [];
      return (
        <details key={id} className="powerRow">
          <summary><b>{theme.name?.en || id}</b><small>level {theme.minLevel} to {theme.maxLevel}</small></summary>
          <div className="editorCard">
            <PlainTranslationField label="Name" value={theme.name} disabled={disabled} onChange={(language, text) => change(id, { name: { ...asRecord(theme.name), [language]: text } })} />
            <div className="fieldRow">
              {['minLevel', 'maxLevel'].map((key) => <NumberInput key={key} label={key === 'minLevel' ? 'From level' : 'To level'} min={1} max={100} allowDecimal={false} value={Number(theme[key] ?? 1)} disabled={disabled} onChange={(next) => next !== '' && change(id, { [key]: Number(next) })} />)}
            </div>
            <AssetMultiSelect label="Close range" choices={mobs} value={theme.enemies} disabled={disabled} onChange={(next) => change(id, { enemies: next })} />
            <AssetMultiSelect label="Archers" hint="Without any, more of the others come." choices={mobs} value={theme.archers} disabled={disabled} onChange={(next) => change(id, { archers: next })} />
            <AssetMultiSelect label="Leaders" choices={mobs} value={theme.leaders} disabled={disabled} onChange={(next) => change(id, { leaders: next })} />
            <TagsInput label="First names of leaders" value={Array.isArray(theme.names) ? theme.names.map(String) : []} disabled={disabled} onChange={(next) => change(id, { names: next })} />
            <span>Bynames of leaders</span>
            {epithets.map((entry, index) => <div key={index} className="listRow">
              {(['en', 'de'] as const).map((language) => <TextInput key={language} aria-label={language === 'en' ? 'English' : 'German'} placeholder={language === 'en' ? 'English' : 'German'} value={String(entry[language] ?? '')} disabled={disabled}
                onChange={(event) => change(id, { epithets: epithets.map((other, at) => at === index ? { ...other, [language]: event.currentTarget.value } : other) })} />)}
              <RemoveButton label="Remove byname" disabled={disabled} onClick={() => change(id, { epithets: epithets.filter((_, at) => at !== index) })} />
            </div>)}
            <AddButton disabled={disabled} onClick={() => change(id, { epithets: [...epithets, { en: '', de: '' }] })}>Byname</AddButton>
            <Button size="compact-sm" variant="subtle" color="red" w="fit-content" disabled={disabled} onClick={() => update('themes', omit(themes, [id]))}>Remove these enemies</Button>
          </div>
        </details>
      );
    })}
    <div className="listRow">
      <TextInput label="New enemies" placeholder="bandits" value={added} disabled={disabled} error={added in themes ? 'Already exists' : undefined} onChange={(event) => setAdded(event.currentTarget.value.toLowerCase())} />
      <Button className="narrow" disabled={disabled || !/^[a-z][a-z0-9_-]{0,47}$/.test(added) || added in themes} onClick={() => {
        update('themes', { ...themes, [added]: { name: { en: '', de: '' }, minLevel: 1, maxLevel: 10, enemies: [], archers: [], leaders: [], names: [], epithets: [] } });
        setAdded('');
      }}>Add</Button>
    </div>
  </>;
}
