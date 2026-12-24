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
    <ScrollArea h="calc(100vh - 150px)">
      <div className="dialogueWorkspace">
        <div className="dialogueGraph">{content}</div>
        <Paper className="dialogueInspector" p="md" withBorder>
          <DialogueValidation errors={errors} />
          <DialogueInspector doc={doc} selection={selected} catalog={catalog} assets={assets} variables={variables} disabled={disabled} onMutate={mutate} />
        </Paper>
      </div>
    </ScrollArea>
  );

  return (
    <Box p="lg">
      <Group justify="space-between" mb="md">
        <Box>
          <Title order={2}>{selectedPath || 'New dialogue'}</Title>
          <Text c="dimmed" size="sm">Dialogue graph editor</Text>
        </Box>
        <Group gap="xs">
          <Badge variant="outline">dialogues</Badge>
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
              {doc.stages.length === 0 && <Text c="dimmed">No stages configured.</Text>}
            </>)}</Tabs.Panel>
            <Tabs.Panel value="talk" pt="md">{withInspector(<DialogueTalk key={selectedPath} doc={doc} names={names} selection={selected} onSelect={setSelection} />)}</Tabs.Panel>
          </>
        )}
        <Tabs.Panel value="yaml" pt="md">
          <ScrollArea h="calc(100vh - 150px)">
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
          <Text fw={700}>Dialogue root</Text>
          <Text size="xs" c="dimmed">{String(asRecord(doc.sender).en || asRecord(doc.sender).de || doc.sender || 'No sender')}</Text>
        </Box>
        <Badge variant="light">{doc.stages.length} stages</Badge>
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
        <Badge size="sm" variant="light">{stage.options.length} options</Badge>
      </Group>
      <Stack gap={6}>
        <DialogueSteps label="Only if" entries={stage.conditions} names={names} />
        {stage.messages.map((message, index) => (
          <button key={`message-${index}`} type="button" className={`dialogueNode message ${selection.kind === 'message' && selection.stageKey === stage.key && selection.index === index ? 'selectedNode' : ''}`} onClick={(event) => { event.stopPropagation(); onSelect({ kind: 'message', stageKey: stage.key, index }); }}>
            <span>{plainText(message.text) || 'Empty message'}</span>
            {message.delay !== '' && <small>{message.delay} ticks</small>}
          </button>
        ))}
        <DialogueSteps label="Then" entries={stage.actions} names={names} />
        {stage.options.map((option, index) => (
          <button key={`option-${index}`} type="button" className={`dialogueNode option ${selection.kind === 'option' && selection.stageKey === stage.key && selection.index === index ? 'selectedNode' : ''}`} onClick={(event) => { event.stopPropagation(); onSelect({ kind: 'option', stageKey: stage.key, index }); }}>
            <span>{plainText(option.text) || 'Empty option'}</span>
            <small>→ {option.next ? stageLabel(doc, option.next) : 'End of the dialogue'}{option.default ? ', default' : ''}</small>
            <DialogueSteps entries={option.actions} names={names} />
          </button>
        ))}
      </Stack>
      <Group gap="xs" mt="sm">
        <Button size="compact-xs" variant="subtle" disabled={disabled} onClick={(event) => { event.stopPropagation(); onMutate((draft) => addMessage(draft, stage.key)); }}>Message</Button>
        <Button size="compact-xs" variant="subtle" disabled={disabled} onClick={(event) => { event.stopPropagation(); onMutate((draft) => addOption(draft, stage.key)); }}>Option</Button>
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
        <Text fw={700}>Root</Text>
        <ValueField label="sender" description="Speaker name shown above the dialogue." value={translatableFrom(doc.sender)} kind="translatable" disabled={disabled} variables={variables} onChange={(value) => onMutate((draft) => { draft.sender = translatableMap(value); })} />
        <DialogueNpcIdField value={doc.npcId} assets={assets} disabled={disabled} onChange={(value) => onMutate((draft) => { draft.npcId = value; })} />
        <ValueField label="canStartFromNPC" description="If false, only actions/scripts can start this dialogue." value={doc.canStartFromNPC} kind="boolean" disabled={disabled} onChange={(value) => onMutate((draft) => { draft.canStartFromNPC = Boolean(value); })} />
        <NamedTemplateEditor value={doc.extras.templates} assets={assets} catalog={catalog} disabled={disabled}
          onChange={(next) => onMutate((draft) => { draft.extras.templates = next; })} />
        <QxlSlotEditor templates={{ ...assets.templates, ...asRecord(doc.extras.templates) }} title="Root conditions" slot="conditions" category="condition" entries={doc.conditions} catalog={catalog} assets={assets} variableOptions={variables} disabled={disabled} onChange={(entries) => onMutate((draft) => { draft.conditions = entries; })} />
        <ValueField label="Raw extras" value={doc.extras} kind="raw" disabled={disabled} onChange={(value) => onMutate((draft) => { draft.extras = asRecord(value); })} />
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
      <NumberInput label="Index" description="Numeric stage key referenced by option next=..." value={Number(stage.key)} disabled={disabled} onChange={(value) => onMutate((draft) => renameStage(draft, stage.key, String(value ?? stage.key)))} />
      <TextInput label="id" description="Human-readable stage id used for debugging." value={stage.id} disabled={disabled} onChange={(event) => onMutate((draft) => { findStage(draft, stage.key).id = event.currentTarget.value; })} />
      <ValueField label="autoNext" description="Automatically continue after all messages finish." value={stage.autoNext} kind="boolean" disabled={disabled} onChange={(value) => onMutate((draft) => { findStage(draft, stage.key).autoNext = Boolean(value); })} />
      <QxlSlotEditor templates={{ ...assets.templates, ...asRecord(doc.extras.templates) }} title="Conditions" slot="conditions" category="condition" entries={stage.conditions} catalog={catalog} assets={assets} variableOptions={variables} disabled={disabled} onChange={(entries) => onMutate((draft) => { findStage(draft, stage.key).conditions = entries; })} />
      <QxlSlotEditor templates={{ ...assets.templates, ...asRecord(doc.extras.templates) }} title="Actions" slot="actions" category="action" entries={stage.actions} catalog={catalog} assets={assets} variableOptions={variables} disabled={disabled} onChange={(entries) => onMutate((draft) => { findStage(draft, stage.key).actions = entries; })} />
      <ValueField label="Raw extras" value={stage.extras} kind="raw" disabled={disabled} onChange={(value) => onMutate((draft) => { findStage(draft, stage.key).extras = asRecord(value); })} />
      <Text size="xs" c="dimmed">{stage.options.length} branches from this stage. Targets: {stage.options.map((option) => option.next ? stageLabel(doc, option.next) : 'End').join(', ') || 'none'}</Text>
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
      <ValueField label="Message" description="Localized dialogue line. English and German are saved as en=...; de=..." value={message.text} kind="translatable" disabled={disabled} variables={variables} onChange={(value) => onMutate((draft) => { findStage(draft, stage.key).messages[index].text = String(value ?? ''); })} />
      <NumberInput label="Delay" description="Optional delay in ticks. Empty means no suffix is written." value={message.delay} disabled={disabled} onChange={(value) => onMutate((draft) => { findStage(draft, stage.key).messages[index].delay = value === '' ? '' : Number(value ?? 0); })} />
    </Stack>
  );
}

function DialogueNpcIdField({ value, assets, disabled, onChange }: { value: unknown; assets: AssetCatalog; disabled: boolean; onChange: (value: unknown) => void }) {
  const options = uniqueAssetOptions(assets.mobs || []);
  return (
    <>
      <TextInput
        label="npcId"
        description="Optional Aether NPC id that starts this dialogue. You can type manually or pick a suggestion."
        value={value == null ? '' : String(value)}
        disabled={disabled}
        list="dialogue-npc-id-options"
        placeholder="Aether NPC id"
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
  const stageOptions = [{ value: '', label: 'End dialogue' }, ...doc.stages.map((item) => ({ value: item.key, label: stageLabel(doc, item.key) }))];
  return (
    <Stack gap="sm">
      <Group justify="space-between">
        <Text fw={700}>Option {index + 1}</Text>
        <MoveDeleteButtons disabled={disabled} canUp={index > 0} canDown={index < stage.options.length - 1} onUp={() => onMutate((draft) => moveOption(draft, stage.key, index, -1))} onDown={() => onMutate((draft) => moveOption(draft, stage.key, index, 1))} onDelete={() => onMutate((draft) => deleteOption(draft, stage.key, index))} />
      </Group>
      <ValueField label="text" description="Player-facing option text." value={option.text} kind="translatable" disabled={disabled} variables={variables} onChange={(value) => onMutate((draft) => { findStage(draft, stage.key).options[index].text = String(value ?? ''); })} />
      <ValueField label="hint" description="Optional hover/help text." value={option.hint} kind="translatable" disabled={disabled} variables={variables} onChange={(value) => onMutate((draft) => { findStage(draft, stage.key).options[index].hint = String(value ?? ''); })} />
      <Select label="next" description="Branch target. End dialogue writes no next= field." data={stageOptions} value={option.next} disabled={disabled} searchable onChange={(value) => onMutate((draft) => { findStage(draft, stage.key).options[index].next = value || ''; })} />
      <ValueField label="default" description="Default option for keyboard/auto selection." value={option.default} kind="boolean" disabled={disabled} onChange={(value) => onMutate((draft) => { findStage(draft, stage.key).options[index].default = Boolean(value); })} />
      <QxlSlotEditor title="Option actions" slot="actions" category="action" entries={option.actions} catalog={catalog} assets={assets} variableOptions={variables} disabled={disabled} onChange={(entries) => onMutate((draft) => { findStage(draft, stage.key).options[index].actions = entries; })} />
      {option.extras.length > 0 && <Textarea label="Unsupported option fragments" value={option.extras.join('\n')} disabled={disabled} autosize minRows={2} onChange={(event) => onMutate((draft) => { findStage(draft, stage.key).options[index].extras = event.currentTarget.value.split('\n').filter(Boolean); })} />}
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
  if (entries.length === 0) return <Alert color="green" variant="light" mb="sm">No dialogue issues detected.</Alert>;
  return (
    <Alert color="red" variant="light" mb="sm" title={`${entries.length} issue${entries.length === 1 ? '' : 's'}`}>
      <Stack gap={2}>{entries.map(([field, message]) => <Text key={field} size="sm"><b>{field}</b>: {message}</Text>)}</Stack>
    </Alert>
  );
}
