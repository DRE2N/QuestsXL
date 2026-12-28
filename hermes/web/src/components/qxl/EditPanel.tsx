import { useState } from 'react';
import { Button, Group, NumberInput, Paper, Select, Stack, Text, TextInput } from '@mantine/core';
import { IconAlertTriangle, IconArrowDown, IconArrowUp, IconTrash } from '@tabler/icons-react';
import type { AssetCatalog, Catalog, QxlDocument, QxlInteraction, QxlStage, Selection, VariableOption } from '../../api/types';
import { variablesForQxlSelection } from '../../catalog/variables';
import type { Names } from '../../model/describe';
import { paramLabel } from '../../model/labels';
import { addChronicleOffer, asRecord, deleteInteraction, deleteStage, findEntry, moveStage, renameInteraction, renameRewardSlot, renameStage, rootFieldKind, rootFields } from '../../model/qxlDocument';
import { selectionTrail } from '../../model/trail';
import { BUDGET, BudgetEditor } from '../authoring/BudgetEditor';
import { PayoutSummary } from '../authoring/PayoutView';
import { CommitInput } from '../fields/CommitInput';
import { ValueField } from '../fields/ValueField';
import { IncidentSettings } from '../incidents/IncidentSettings';
import { EntryEditor, ExtrasEditor, MoreSettings, Tool } from './EntryEditor';
import { EventVariantsEditor } from './EventVariantsEditor';
import type { Issue, MutateDoc } from './graph/GraphContext';
import { NamedTemplateEditor } from './NamedTemplateEditor';

const ROOT_HELP: Record<string, string> = {
  range: 'Players within this many blocks take part.',
  canActivateRange: 'Players must come this close to start the event. The same as the range if it is not set.',
  timeoutSeconds: 'The event fails when this time is over. Empty means no limit.',
  cooldown: 'Time until the event can start again.',
  autoStart: 'Starts as soon as a player is close enough.',
  giveAllRewards: 'Off means that only the highest tier a player reached is given.'
};

/** An incident has these in its own settings, or gets them from its places. */
const INCIDENT_FIELDS = ['displayName', 'startLocation', 'range', 'canActivateRange', 'timeoutSeconds', 'cooldown', 'autoStart'];

const PURPOSES = [{ value: 'world', label: 'All players' }, { value: 'training', label: 'Training' }, { value: 'test', label: 'Tests of the team' }];

type EditorProps = { disabled: boolean; assets: AssetCatalog; variables: VariableOption[]; onMutate: MutateDoc };

/** Settings of whatever is selected in the graph. */
export function EditPanel({ doc, contentId, selection, catalog, names, issues, disabled, assets, onMutate, onSelect }: {
  doc: QxlDocument; contentId: string; selection: Selection; catalog: Catalog; names: Names; issues: Map<string, Issue[]>;
  disabled: boolean; assets: AssetCatalog; onMutate: MutateDoc; onSelect: (selection: Selection) => void;
}) {
  const entry = selection.kind === 'entry' ? findEntry(doc, selection.id)?.entry : undefined;
  const stage = selection.kind === 'stage' ? doc.stages.find((item) => item.id === selection.id) : undefined;
  const interaction = selection.kind === 'interaction' ? doc.interactions.find((item) => item.id === selection.id)
    : selection.kind === 'root' && doc.interactions.length === 1 ? doc.interactions[0] : undefined;
  const variables = variablesForQxlSelection(doc, selection, catalog);
  const props = { disabled, assets, variables, onMutate };
  const trail = selectionTrail(doc, interaction ? { kind: 'interaction', id: interaction.id } : selection, names);
  const problems = entry ? issues.get(entry.id) : stage ? issues.get(`stage:${stage.id}`) : undefined;
  return (
    <Stack p="md" gap="sm">
      <nav className="editTrail" aria-label="Selected step">
        {trail.map((part, index) => index < trail.length - 1
          ? <span key={index}><button type="button" onClick={() => onSelect(part.selection)}>{part.label}</button></span>
          : <h2 key={index}>{part.label}</h2>)}
      </nav>
      {problems?.map((problem) => <p key={problem.message} className={`editProblem ${problem.severity}`}><IconAlertTriangle size={16} aria-hidden />{problem.message}</p>)}
      {entry ? <EntryEditor key={`${entry.id} ${entry.type}`} entry={entry} docType={doc.type} catalog={catalog} templates={{ ...assets.templates, ...asRecord(doc.metadata.templates) }} {...props} />
        : stage ? <StageEditor stage={stage} ownerId={contentId} doc={doc} {...props} />
          : interaction ? <><InteractionEditor key={interaction.id} interaction={interaction} doc={doc} {...props} />{selection.kind === 'root' && <RootEditor doc={doc} catalog={catalog} {...props} />}</>
            : <RootEditor doc={doc} catalog={catalog} {...props} />}
    </Stack>
  );
}

function RootEditor({ doc, catalog, disabled, assets, variables, onMutate }: EditorProps & { doc: QxlDocument; catalog: Catalog }) {
  const isEvent = doc.type === 'events';
  const { incident } = doc;
  const fields = ['macros', 'globalObjectives', 'interactions'].includes(doc.type) ? []
    : rootFields(doc.type, doc.metadata).filter((field) => field !== 'templates' && !(isEvent && ['variants', 'variables', BUDGET, 'purpose'].includes(field))
      && !(incident && (INCIDENT_FIELDS.includes(field) || field === 'giveAllRewards' && doc.rewards.length === 0)));
  return (
    <>
      {doc.type === 'interactions' && doc.interactions.length !== 1 && <Text size="sm" c="dimmed">Select an interaction or a step to edit it.</Text>}
      {incident && <IncidentSettings doc={doc} disabled={disabled} onMutate={onMutate} />}
      {fields.map((field) => <ValueField key={field} name={field} label={doc.type === 'periodicQuests' ? field : paramLabel(field)} description={ROOT_HELP[field]} kind={rootFieldKind(field)}
        value={field === 'giveAllRewards' ? doc.metadata[field] ?? true : doc.metadata[field]} disabled={disabled} assets={assets} variables={variables}
        onChange={(value) => onMutate((draft) => { if (value === undefined) delete draft.metadata[field]; else draft.metadata[field] = value; })} />)}
      {isEvent && !incident && <Select label="Made for" description="Training and tests never count for daily and weekly quests." allowDeselect={false} data={PURPOSES} value={String(doc.metadata.purpose ?? 'world').toLowerCase()} disabled={disabled}
        onChange={(next) => onMutate((draft) => { if (!next || next === 'world') delete draft.metadata.purpose; else draft.metadata.purpose = next; })} />}
      {isEvent && !incident?.recipe.regional && <BudgetEditor value={doc.metadata[BUDGET]} disabled={disabled} onChange={(value) => onMutate((draft) => { if (value === undefined) delete draft.metadata[BUDGET]; else draft.metadata[BUDGET] = value; })} />}
      {isEvent && doc.metadata[BUDGET] == null && <PayoutSummary />}
      {isEvent && doc.rewards.length > 0 && <Stack gap={6}>
        <Text fw={600} size="sm">Reward tiers</Text>
        <Text size="xs" c="dimmed">Participation a player needs. What they get is in the graph.</Text>
        {doc.rewards.map((reward) => <Group key={reward.threshold} gap="xs" align="start" wrap="nowrap">
          <CommitInput label="" value={reward.threshold} disabled={disabled} onCommit={(next) => onMutate((draft) => renameRewardSlot(draft, reward.threshold, next))}
            validate={(next) => !/^\d+$/.test(next) ? 'Must be a number' : doc.rewards.some((item) => item.threshold === next) ? 'Exists already' : undefined} />
          <Tool label={`Delete the tier ${reward.threshold}`} color="red" disabled={disabled} onClick={() => onMutate((draft) => { draft.rewards = draft.rewards.filter((item) => item.threshold !== reward.threshold); })}><IconTrash size={16} /></Tool>
        </Group>)}
      </Stack>}
      {doc.type === 'macros' && Object.keys(doc.rootSlots).map((name) => <CommitInput key={name} label="Macro" value={name} disabled={disabled}
        validate={(next) => next in doc.rootSlots ? 'Exists already' : undefined}
        onCommit={(next) => onMutate((draft) => { draft.rootSlots = Object.fromEntries(Object.entries(draft.rootSlots).map(([key, entries]) => [key === name ? next : key, entries])); })} />)}
      {doc.type === 'periodicQuests' && <ChronicleTools doc={doc} disabled={disabled} onMutate={onMutate} />}
      {isEvent && !incident && <MoreSettings label="Alliance variants"><EventVariantsEditor doc={doc} disabled={disabled} onMutate={onMutate} assets={assets} /></MoreSettings>}
      <MoreSettings label="Reusable templates"><NamedTemplateEditor value={doc.metadata.templates} assets={assets} catalog={catalog} disabled={disabled}
        onChange={(next) => onMutate((draft) => { draft.metadata.templates = next; })} /></MoreSettings>
      <ExtrasEditor value={doc.extras} disabled={disabled} onChange={(value) => onMutate((draft) => { draft.extras = value; })} />
    </>
  );
}

const STAGE_TEXTS = ['startMessage', 'completeMessage', 'description'];

function StageEditor({ stage, ownerId, doc, disabled, assets, variables, onMutate }: EditorProps & { stage: QxlStage; ownerId: string; doc: QxlDocument }) {
  const change = (mutator: (target: QxlStage) => void) => onMutate((draft) => { const target = draft.stages.find((item) => item.id === stage.id); if (target) mutator(target); });
  const extras = Object.fromEntries(Object.entries(stage.extras).filter(([key]) => !STAGE_TEXTS.includes(key)));
  return (
    <>
      <Group gap={4}>
        <Tool label="Move earlier" disabled={disabled || doc.stages[0] === stage} onClick={() => onMutate((draft) => moveStage(draft, stage.id, -1))}><IconArrowUp size={16} /></Tool>
        <Tool label="Move later" disabled={disabled || doc.stages.at(-1) === stage} onClick={() => onMutate((draft) => moveStage(draft, stage.id, 1))}><IconArrowDown size={16} /></Tool>
        <Tool label="Delete the stage" color="red" disabled={disabled} onClick={() => onMutate((draft) => deleteStage(draft, stage.id))}><IconTrash size={16} /></Tool>
      </Group>
      {STAGE_TEXTS.map((field) => <ValueField key={field} label={paramLabel(field)} value={stage.extras[field]} kind="translatable" disabled={disabled} assets={assets} variables={variables}
        onChange={(value) => change((target) => { if (value == null || value === '') delete target.extras[field]; else target.extras[field] = value; })} />)}
      <MoreSettings>
        <CommitInput label="Number of the stage" description="Steps that jump here are changed with it." value={stage.id} disabled={disabled}
          validate={(next) => !/^-?\d+$/.test(next) ? 'Must be a whole number' : doc.stages.some((item) => Number(item.id) === Number(next)) ? 'Exists already' : undefined}
          onCommit={(next) => onMutate((draft) => renameStage(draft, stage.id, next, ownerId) ? { kind: 'stage', id: String(Number(next)) } : undefined)} />
        <ExtrasEditor value={extras} disabled={disabled} onChange={(value) => change((target) => {
          target.extras = { ...Object.fromEntries(STAGE_TEXTS.filter((key) => key in target.extras).map((key) => [key, target.extras[key]])), ...value };
        })} />
      </MoreSettings>
    </>
  );
}

function InteractionEditor({ interaction, doc, disabled, assets, variables, onMutate }: EditorProps & { interaction: QxlInteraction; doc: QxlDocument }) {
  const change = (mutator: (target: QxlInteraction) => void) => onMutate((draft) => { const target = draft.interactions.find((item) => item.id === interaction.id); if (target) mutator(target); });
  return (
    <>
      <Group gap={4} align="end" wrap="nowrap">
        <CommitInput label="ID" value={interaction.id} disabled={disabled} validate={(next) => doc.interactions.some((item) => item.id === next) ? 'Exists already' : undefined}
          onCommit={(next) => onMutate((draft) => { renameInteraction(draft, interaction.id, next); return { kind: 'interaction', id: next }; })} />
        <Tool label="Delete the interaction" color="red" disabled={disabled} onClick={() => onMutate((draft) => deleteInteraction(draft, interaction.id))}><IconTrash size={16} /></Tool>
      </Group>
      {['world', 'x', 'y', 'z', 'radius', 'repeatable'].map((field) => <ValueField key={field} name={field} label={paramLabel(field)} kind={rootFieldKind(field)}
        value={field === 'world' ? interaction.params[field] ?? 'Erethon' : interaction.params[field]} disabled={disabled} assets={assets} variables={variables}
        onChange={(value) => change((target) => { target.params[field] = value; })} />)}
      <ExtrasEditor value={interaction.extras} disabled={disabled} onChange={(value) => change((target) => { target.extras = value; })} />
    </>
  );
}

const CHRONICLE_DEFAULTS: Record<string, unknown> = {
  'chronicle.enabled': true,
  'chronicle.markScore': 'chronicle_marks',
  'chronicle.marks.perDaily': 1,
  'chronicle.marks.perWeekly': 3,
  'chronicle.marks.dailyBonus': 2,
  'chronicle.marks.weeklyBonus': 5,
  'chronicle.marks.perMasteryPoint': 1,
  'chronicle.rerolls.daily': 1,
  'chronicle.rerolls.weekly': 1,
  'chronicle.rerolls.cost': 0,
  'chronicle.shop.offersPerWeek': 3
};

function ChronicleTools({ doc, disabled, onMutate }: { doc: QxlDocument; disabled: boolean; onMutate: MutateDoc }) {
  const [offerId, setOfferId] = useState('');
  const hasChronicle = Object.keys(doc.metadata).some((key) => key.startsWith('chronicle.'));
  return (
    <Paper p="sm" withBorder className="slotBox">
      <Text fw={600}>Chronicle</Text>
      <Text size="xs" c="dimmed" mb="xs">Players earn chronicle marks from daily and weekly quests, can reroll unfinished quests and spend marks on a weekly rotating selection of offers (/chronik).</Text>
      {!hasChronicle && <Button size="xs" variant="light" disabled={disabled} onClick={() => onMutate((draft) => { Object.assign(draft.metadata, CHRONICLE_DEFAULTS); })}>Enable chronicle</Button>}
      {hasChronicle && <>
        <NumberInput size="xs" mb="xs" min={0} allowDecimal={false} disabled={disabled} label="Marks per surplus mastery point"
          description="Paid when a player with every mastery unlocked earns another point through XP."
          value={Number(doc.metadata['chronicle.marks.perMasteryPoint'] ?? 1)}
          onChange={(value) => onMutate((draft) => { draft.metadata['chronicle.marks.perMasteryPoint'] = Math.max(0, Number(value) || 0); })} />
        <Group align="end" gap="xs">
          <TextInput size="xs" label="New offer id" placeholder="coin_purse" value={offerId} disabled={disabled} onChange={(event) => setOfferId(event.currentTarget.value)} />
          <Button size="xs" variant="light" disabled={disabled || !offerId.trim()} onClick={() => { onMutate((draft) => { addChronicleOffer(draft, offerId); }); setOfferId(''); }}>Add offer</Button>
        </Group>
      </>}
    </Paper>
  );
}
