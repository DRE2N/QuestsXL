import { Advanced } from '../editor/EditorFrame';
import { useMemo, useState, type ReactNode } from 'react';
import { ActionIcon, Alert, Badge, Box, Button, Group, NumberInput, Paper, ScrollArea, Select, Stack, Tabs, Text, Title, Textarea, TextInput, Tooltip } from '@mantine/core';
import { IconArrowDown, IconArrowUp, IconPlus, IconTrash } from '@tabler/icons-react';
import type { AssetCatalog, Catalog, QxlEntry, VariableOption } from '../../api/types';
import { allVariableOptions } from '../../catalog/variables';
import { ValueField } from '../fields/ValueField';
import { RawYamlEditor } from '../fields/RawYamlEditor';
import { createNames, describeEntry, plainText, type Names } from '../../model/describe';
import { PhraseView } from '../qxl/graph/StepList';
import { StepIcon } from '../qxl/graph/stepIcons';
import { QxlSlotEditor } from '../qxl/QxlSlotEditor';
import { NamedTemplateEditor } from '../qxl/NamedTemplateEditor';
import {
  parseDialogueDocument, serializeDialogueDocument, validateDialogue, addStage, deleteStage, renameStage, addMessage, deleteMessage, moveMessage, addOption, deleteOption, moveOption, normalizeSelection, cloneDialogue, findStage, stageLabel, dialogueNpcOptionLabel, uniqueAssetOptions, translatableFrom, translatableMap, asRecord,
  type DialogueDocument, type DialogueMessage, type DialogueOption, type DialogueSelection, type DialogueStage
} from '../../model/dialogue';
import { DialogueTalk } from './DialogueTalk';
import { dialogueAdvice } from '../../model/dialogueTalk';
import { patchYaml } from '../../model/yamlPatch';

export function DialogueWorkspace({ selectedPath, yaml, catalog, assets, disabled, onYamlChange }: { selectedPath: string; yaml: string; catalog: Catalog; assets: AssetCatalog; disabled: boolean; onYamlChange: (yaml: string) => void }) {
  const doc = useMemo(() => parseDialogueDocument(yaml, catalog), [yaml, catalog]);
  const [selection, setSelection] = useState<DialogueSelection>({ kind: 'root' });
  const selected = normalizeSelection(selection, doc);
  const errors = validateDialogue(doc);
  const variables = useMemo(() => allVariableOptions(catalog), [catalog]);
  const names = useMemo(() => createNames(assets, ''), [assets]);

  const commit = (next: DialogueDocument, nextSelection = selected) => {
    onYamlChange(patchYaml(yaml, serializeDialogueDocument(doc, catalog), serializeDialogueDocument(next, catalog)));
    setSelection(nextSelection);
  };
  const mutate = (mutator: (draft: DialogueDocument) => DialogueSelection | void) => {
    const draft = cloneDialogue(doc);
    const nextSelection = mutator(draft) || selected;
    commit(draft, nextSelection);
  };

  const withInspector = (content: ReactNode) => (
    <ScrollArea h="calc(100dvh - var(--app-shell-header-height, 54px) - 96px)">
      <div className="dialogueWorkspace">
        <div className="dialogueGraph">{content}</div>
        <Paper className="dialogueInspector" p="md" withBorder>
          <DialogueValidation errors={errors} />
          <DialogueAdvice doc={doc} onSelect={setSelection} />
          <DialogueInspector doc={doc} selection={selected} catalog={catalog} assets={assets} variables={variables} disabled={disabled} onMutate={mutate} />
        </Paper>
      </div>
    </ScrollArea>
  );

  return (
    <Box p="lg">
      <Group justify="space-between" mb="md">
        <Group gap="sm" align="baseline">
          <Title order={2}>{senderName(doc) || 'New dialogue'}</Title>
          <Text c="dimmed" size="sm">{selectedPath}</Text>
        </Group>
        <Group gap="xs">
          <Button size="xs" variant="light" leftSection={<IconPlus size={14} />} disabled={disabled || Boolean(doc.parseError)} onClick={() => mutate(addStage)}>
            Stage
          </Button>
        </Group>
      </Group>
      <Tabs defaultValue="editor" className="centerTabs" keepMounted={false}>
        <Tabs.List>
          <Tabs.Tab value="editor">Editor</Tabs.Tab>
          <Tabs.Tab value="talk">Talk</Tabs.Tab>
          <Tabs.Tab value="yaml">Raw YAML</Tabs.Tab>
        </Tabs.List>
        {doc.parseError ? ['editor', 'talk'].map((tab) => (
          <Tabs.Panel key={tab} value={tab} pt="md"><Text c="red" fw={700}>The YAML has an error, so the dialogue can't be shown.</Text><Text size="sm">{doc.parseError}</Text></Tabs.Panel>
        )) : (
          <>
            <Tabs.Panel value="editor" pt="md">{withInspector(<>
              <DialogueRootCard doc={doc} selected={selected.kind === 'root'} onSelect={() => setSelection({ kind: 'root' })} />
              {doc.stages.map((stage) => (
                <StageCard key={stage.key} stage={stage} doc={doc} names={names} selection={selected} onSelect={setSelection} onMutate={mutate} disabled={disabled} />
              ))}
              {doc.stages.length === 0 && <Text c="dimmed">This dialogue has no stages yet.</Text>}
            </>)}</Tabs.Panel>
            <Tabs.Panel value="talk" pt="md">{withInspector(<DialogueTalk key={selectedPath} doc={doc} names={names} selection={selected} onSelect={setSelection} />)}</Tabs.Panel>
          </>
        )}
        <Tabs.Panel value="yaml" pt="md">
          <ScrollArea h="calc(100dvh - var(--app-shell-header-height, 54px) - 96px)">
            <RawYamlEditor value={yaml} onChange={onYamlChange} minRows={32} disabled={disabled} />
          </ScrollArea>
        </Tabs.Panel>
      </Tabs>
    </Box>
  );
}

function DialogueRootCard({ doc, selected, onSelect }: { doc: DialogueDocument; selected: boolean; onSelect: () => void }) {
  return (
    <Paper className={`dialogueStageCard clickable ${selected ? 'selectedNode' : ''}`} withBorder onClick={onSelect}>
      <Group justify="space-between">
        <Box>
          <Text fw={700}>{senderName(doc) || 'Nobody speaks yet'}</Text>
          <Text size="xs" c="dimmed">Who speaks and when</Text>
        </Box>
        <Badge variant="light">{doc.stages.length === 1 ? '1 stage' : `${doc.stages.length} stages`}</Badge>
      </Group>
    </Paper>
  );
}

function StageCard({ stage, doc, names, selection, onSelect, onMutate, disabled }: { stage: DialogueStage; doc: DialogueDocument; names: Names; selection: DialogueSelection; onSelect: (selection: DialogueSelection) => void; onMutate: (mutator: (draft: DialogueDocument) => DialogueSelection | void) => void; disabled: boolean }) {
  return (
    <Paper className={`dialogueStageCard clickable ${selection.kind === 'stage' && selection.stageKey === stage.key ? 'selectedNode' : ''}`} withBorder onClick={() => onSelect({ kind: 'stage', stageKey: stage.key })}>
      <Group justify="space-between" mb="sm">
        <Box>
          <Text fw={700}>Stage {stage.key}</Text>
          <Text size="xs" c="dimmed">{stage.id}</Text>
        </Box>
        <Badge size="sm" variant="light">{stage.options.length === 1 ? '1 answer' : `${stage.options.length} answers`}</Badge>
      </Group>
      <Stack gap={6}>
        <DialogueSteps label="Only if" entries={stage.conditions} names={names} />
        {stage.messages.map((message, index) => (
          <button key={`message-${index}`} type="button" className={`dialogueNode message ${selection.kind === 'message' && selection.stageKey === stage.key && selection.index === index ? 'selectedNode' : ''}`} onClick={(event) => { event.stopPropagation(); onSelect({ kind: 'message', stageKey: stage.key, index }); }}>
            <span>{plainText(message.text) || 'Empty message'}</span>
            {message.delay !== '' && <small>{Number(message.delay) / 20} s</small>}
          </button>
        ))}
        <DialogueSteps label="Then" entries={stage.actions} names={names} />
        {stage.options.map((option, index) => (
          <button key={`option-${index}`} type="button" className={`dialogueNode option ${selection.kind === 'option' && selection.stageKey === stage.key && selection.index === index ? 'selectedNode' : ''}`} onClick={(event) => { event.stopPropagation(); onSelect({ kind: 'option', stageKey: stage.key, index }); }}>
            <span>{plainText(option.text) || 'Empty answer'}</span>
            <small>→ {option.next ? stageLabel(doc, option.next) : 'End of the dialogue'}{option.default ? ', default' : ''}</small>
            <DialogueSteps entries={option.actions} names={names} />
          </button>
        ))}
      </Stack>
      <Group gap="xs" mt="sm">
        <Button size="compact-xs" variant="subtle" disabled={disabled} onClick={(event) => { event.stopPropagation(); onMutate((draft) => addMessage(draft, stage.key)); }}>+ Message</Button>
        <Button size="compact-xs" variant="subtle" disabled={disabled} onClick={(event) => { event.stopPropagation(); onMutate((draft) => addOption(draft, stage.key)); }}>+ Answer</Button>
      </Group>
    </Paper>
  );
}

/** What a stage or option checks and does, in words. It is edited in the panel next to it. */
function DialogueSteps({ label, entries, names }: { label?: string; entries: QxlEntry[]; names: Names }) {
  if (entries.length === 0) return null;
  return (
    <span className="dialogueSteps">
      {label && <small>{label}</small>}
      {entries.map((entry) => <span key={entry.id}><StepIcon category={entry.category} type={entry.type} /><PhraseView phrase={describeEntry(entry, names).title} /></span>)}
    </span>
  );
}

function DialogueInspector({ doc, selection, catalog, assets, variables, disabled, onMutate }: { doc: DialogueDocument; selection: DialogueSelection; catalog: Catalog; assets: AssetCatalog; variables: VariableOption[]; disabled: boolean; onMutate: (mutator: (draft: DialogueDocument) => DialogueSelection | void) => void }) {
  if (selection.kind === 'root') {
    return (
      <Stack gap="sm">
        <Text fw={700}>Dialogue</Text>
        <ValueField label="Speaker" description="The name shown above the dialogue." value={translatableFrom(doc.sender)} kind="translatable" disabled={disabled} variables={variables} onChange={(value) => onMutate((draft) => { draft.sender = translatableMap(value); })} />
        <DialogueNpcIdField value={doc.npcId} assets={assets} disabled={disabled} onChange={(value) => onMutate((draft) => { draft.npcId = value; })} />
        <ValueField label="Starts by talking to the NPC" description="Turn it off if only a quest or an event may start it." value={doc.canStartFromNPC} kind="boolean" disabled={disabled} onChange={(value) => onMutate((draft) => { draft.canStartFromNPC = Boolean(value); })} />
        <QxlSlotEditor templates={{ ...assets.templates, ...asRecord(doc.extras.templates) }} title="Can start if" slot="conditions" category="condition" entries={doc.conditions} catalog={catalog} assets={assets} variableOptions={variables} disabled={disabled} onChange={(entries) => onMutate((draft) => { draft.conditions = entries; })} />
        <Advanced>
          <NamedTemplateEditor value={doc.extras.templates} assets={assets} catalog={catalog} disabled={disabled}
            onChange={(next) => onMutate((draft) => { draft.extras.templates = next; })} />
          {hasExtras(doc.extras) && <ValueField label="Other fields" value={withoutTemplates(doc.extras)} kind="raw" disabled={disabled} onChange={(value) => onMutate((draft) => { draft.extras = { ...asRecord(value), ...(draft.extras.templates === undefined ? {} : { templates: draft.extras.templates }) }; })} />}
        </Advanced>
      </Stack>
    );
  }
  const stage = doc.stages.find((item) => item.key === selection.stageKey);
  if (!stage) return <Text c="dimmed">Select a dialogue entry.</Text>;
  if (selection.kind === 'stage') {
    return <StageInspector stage={stage} doc={doc} catalog={catalog} assets={assets} variables={variables} disabled={disabled} onMutate={onMutate} />;
  }
  if (selection.kind === 'message') {
    const message = stage.messages[selection.index];
    return <MessageInspector stage={stage} message={message} index={selection.index} variables={variables} disabled={disabled} onMutate={onMutate} />;
  }
  if (selection.kind === 'option') {
    const option = stage.options[selection.index];
    return <OptionInspector stage={stage} option={option} index={selection.index} doc={doc} catalog={catalog} assets={assets} variables={variables} disabled={disabled} onMutate={onMutate} />;
  }
  return <Text c="dimmed">Select a dialogue entry.</Text>;
}

function StageInspector({ stage, doc, catalog, assets, variables, disabled, onMutate }: { stage: DialogueStage; doc: DialogueDocument; catalog: Catalog; assets: AssetCatalog; variables: VariableOption[]; disabled: boolean; onMutate: (mutator: (draft: DialogueDocument) => DialogueSelection | void) => void }) {
  return (
    <Stack gap="sm">
      <Group justify="space-between">
        <Text fw={700}>Stage {stage.key}</Text>
        <Button size="xs" color="red" variant="subtle" disabled={disabled} onClick={() => onMutate((draft) => deleteStage(draft, stage.key))}>Delete</Button>
      </Group>
      <NumberInput label="Number" description="Answers lead to a stage by its number." value={Number(stage.key)} disabled={disabled} onChange={(value) => onMutate((draft) => renameStage(draft, stage.key, String(value ?? stage.key)))} />
      <TextInput label="Name" description="Only for you. Players don't see it." value={stage.id} disabled={disabled} onChange={(event) => onMutate((draft) => { findStage(draft, stage.key).id = event.currentTarget.value; })} />
      <ValueField label="Goes on by itself" description="Goes to the next stage after the last message, without an answer." value={stage.autoNext} kind="boolean" disabled={disabled} onChange={(value) => onMutate((draft) => { findStage(draft, stage.key).autoNext = Boolean(value); })} />
      <QxlSlotEditor templates={{ ...assets.templates, ...asRecord(doc.extras.templates) }} title="Only if" slot="conditions" category="condition" entries={stage.conditions} catalog={catalog} assets={assets} variableOptions={variables} disabled={disabled} onChange={(entries) => onMutate((draft) => { findStage(draft, stage.key).conditions = entries; })} />
      <QxlSlotEditor templates={{ ...assets.templates, ...asRecord(doc.extras.templates) }} title="Then" slot="actions" category="action" entries={stage.actions} catalog={catalog} assets={assets} variableOptions={variables} disabled={disabled} onChange={(entries) => onMutate((draft) => { findStage(draft, stage.key).actions = entries; })} />
      {Object.keys(stage.extras).length > 0 && <ValueField label="Other fields" value={stage.extras} kind="raw" disabled={disabled} onChange={(value) => onMutate((draft) => { findStage(draft, stage.key).extras = asRecord(value); })} />}
    </Stack>
  );
}

function MessageInspector({ stage, message, index, variables, disabled, onMutate }: { stage: DialogueStage; message: DialogueMessage; index: number; variables: VariableOption[]; disabled: boolean; onMutate: (mutator: (draft: DialogueDocument) => DialogueSelection | void) => void }) {
  return (
    <Stack gap="sm">
      <Group justify="space-between">
        <Text fw={700}>Message {index + 1}</Text>
        <MoveDeleteButtons disabled={disabled} canUp={index > 0} canDown={index < stage.messages.length - 1} onUp={() => onMutate((draft) => moveMessage(draft, stage.key, index, -1))} onDown={() => onMutate((draft) => moveMessage(draft, stage.key, index, 1))} onDelete={() => onMutate((draft) => deleteMessage(draft, stage.key, index))} />
      </Group>
      <ValueField label="Message" value={message.text} kind="translatable" disabled={disabled} variables={variables} onChange={(value) => onMutate((draft) => { findStage(draft, stage.key).messages[index].text = String(value ?? ''); })} />
      <NumberInput label="Pause before the next one" description="Only without an NPC nearby. Next to one, players click to go on. Empty: long enough to read." suffix=" s" min={0} step={0.5} decimalScale={2} value={message.delay === '' ? '' : Number(message.delay) / 20} disabled={disabled} onChange={(value) => onMutate((draft) => { findStage(draft, stage.key).messages[index].delay = value === '' ? '' : Math.round(Number(value) * 20); })} />
    </Stack>
  );
}

function DialogueNpcIdField({ value, assets, disabled, onChange }: { value: unknown; assets: AssetCatalog; disabled: boolean; onChange: (value: unknown) => void }) {
  const options = uniqueAssetOptions(assets.mobs || []);
  return (
    <>
      <TextInput
        label="NPC"
        description="Players start the dialogue by talking to this mob."
        value={value == null ? '' : String(value)}
        disabled={disabled}
        list="dialogue-npc-id-options"
        placeholder="Choose or type an ID"
        onChange={(event) => onChange(event.currentTarget.value)}
      />
      <datalist id="dialogue-npc-id-options">
        {options.map((option) => (
          <option key={option.id} value={option.id} label={dialogueNpcOptionLabel(option)} />
        ))}
      </datalist>
    </>
  );
}

function OptionInspector({ stage, option, index, doc, catalog, assets, variables, disabled, onMutate }: { stage: DialogueStage; option: DialogueOption; index: number; doc: DialogueDocument; catalog: Catalog; assets: AssetCatalog; variables: VariableOption[]; disabled: boolean; onMutate: (mutator: (draft: DialogueDocument) => DialogueSelection | void) => void }) {
  const stageOptions = [{ value: '', label: 'End of the dialogue' }, ...doc.stages.map((item) => ({ value: item.key, label: stageLabel(doc, item.key) }))];
  return (
    <Stack gap="sm">
      <Group justify="space-between">
        <Text fw={700}>Answer {index + 1}</Text>
        <MoveDeleteButtons disabled={disabled} canUp={index > 0} canDown={index < stage.options.length - 1} onUp={() => onMutate((draft) => moveOption(draft, stage.key, index, -1))} onDown={() => onMutate((draft) => moveOption(draft, stage.key, index, 1))} onDelete={() => onMutate((draft) => deleteOption(draft, stage.key, index))} />
      </Group>
      <ValueField label="Answer" description="What the player says." value={option.text} kind="translatable" disabled={disabled} variables={variables} onChange={(value) => onMutate((draft) => { findStage(draft, stage.key).options[index].text = String(value ?? ''); })} />
      <ValueField label="Hint" description="Shown next to the answer, such as a price. Keep it short." value={option.hint} kind="translatable" disabled={disabled} variables={variables} onChange={(value) => onMutate((draft) => { findStage(draft, stage.key).options[index].hint = String(value ?? ''); })} />
      <Select label="Leads to" data={stageOptions} value={option.next} disabled={disabled} searchable onChange={(value) => onMutate((draft) => { findStage(draft, stage.key).options[index].next = value || ''; })} />
      <ValueField label="Chosen first" description="The answer that is selected when the stage opens." value={option.default} kind="boolean" disabled={disabled} onChange={(value) => onMutate((draft) => { findStage(draft, stage.key).options[index].default = Boolean(value); })} />
      <QxlSlotEditor title="Then" slot="actions" category="action" entries={option.actions} catalog={catalog} assets={assets} variableOptions={variables} disabled={disabled} onChange={(entries) => onMutate((draft) => { findStage(draft, stage.key).options[index].actions = entries; })} />
      {option.extras.length > 0 && <Textarea label="Other settings" value={option.extras.join('\n')} disabled={disabled} autosize minRows={2} onChange={(event) => onMutate((draft) => { findStage(draft, stage.key).options[index].extras = event.currentTarget.value.split('\n').filter(Boolean); })} />}
    </Stack>
  );
}

function MoveDeleteButtons({ disabled, canUp, canDown, onUp, onDown, onDelete }: { disabled: boolean; canUp: boolean; canDown: boolean; onUp: () => void; onDown: () => void; onDelete: () => void }) {
  return (
    <Group gap={4}>
      <Tooltip label="Move up"><ActionIcon variant="subtle" disabled={disabled || !canUp} onClick={onUp}><IconArrowUp size={16} /></ActionIcon></Tooltip>
      <Tooltip label="Move down"><ActionIcon variant="subtle" disabled={disabled || !canDown} onClick={onDown}><IconArrowDown size={16} /></ActionIcon></Tooltip>
      <Tooltip label="Delete"><ActionIcon color="red" variant="subtle" disabled={disabled} onClick={onDelete}><IconTrash size={16} /></ActionIcon></Tooltip>
    </Group>
  );
}

function DialogueValidation({ errors }: { errors: Record<string, string> }) {
  const entries = Object.entries(errors);
  if (entries.length === 0) return null;
  return (
    <Alert color="red" variant="light" mb="sm" title={`${entries.length} problem${entries.length === 1 ? '' : 's'}`}>
      <Stack gap={2}>{entries.map(([field, message]) => <Text key={field} size="sm"><b>{field}</b>: {message}</Text>)}</Stack>
    </Alert>
  );
}

function DialogueAdvice({ doc, onSelect }: { doc: DialogueDocument; onSelect: (selection: DialogueSelection) => void }) {
  const advice = doc.parseError ? [] : dialogueAdvice(doc);
  if (advice.length === 0) return null;
  return (
    <Alert color="yellow" variant="light" mb="sm" title="Hard to read in the game">
      <Stack gap={2} align="flex-start">{advice.map(({ stage, index, text }) => (
        <Button key={`${stage}-${index}`} size="compact-sm" variant="subtle" color="yellow" h="auto" styles={{ label: { whiteSpace: 'normal', textAlign: 'left' } }}
          onClick={() => onSelect(index == null ? { kind: 'stage', stageKey: stage } : { kind: 'message', stageKey: stage, index })}>Stage {stage}: {text}</Button>
      ))}</Stack>
    </Alert>
  );
}

function senderName(doc: DialogueDocument) {
  const sender = asRecord(doc.sender);
  return plainText(String(sender.en || sender.de || (typeof doc.sender === 'string' ? doc.sender : '')));
}

function withoutTemplates(extras: Record<string, unknown>) {
  return Object.fromEntries(Object.entries(extras).filter(([key]) => key !== 'templates'));
}

function hasExtras(extras: Record<string, unknown>) {
  return Object.keys(withoutTemplates(extras)).length > 0;
}
