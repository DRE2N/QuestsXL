import { useMemo, useState } from 'react';
import { ActionIcon, Alert, Badge, Box, Button, Code, Group, Paper, ScrollArea, SimpleGrid, Stack, Tabs, Text, TextInput, Tooltip } from '@mantine/core';
import { parseDocument } from 'yaml';
import { RawYamlEditor } from '../fields/RawYamlEditor';
import type { AssetCatalog } from '../../api/types';

type Data = Record<string, any>;

const ID = /^[a-z0-9_]{1,80}$/;
const MAX_TRIALS = 6;

/** Editor for plugins/Hecate/trials.yml. Mirrors TrialConfig.validate. */
export function HecateTrialsWorkspace({ selectedPath, yaml, disabled, onYamlChange }: { selectedPath: string; yaml: string; assets?: AssetCatalog; disabled: boolean; onYamlChange: (yaml: string) => void }) {
  const parsed = useMemo(() => parseYaml(yaml), [yaml]);
  const trials: Record<string, Data> = isMap(parsed.data.trials) ? parsed.data.trials : {};
  const hints = validate(trials);
  const [newTrial, setNewTrial] = useState('');
  const full = Object.keys(trials).length >= MAX_TRIALS;

  // Edit through the YAML document so the comments in the file survive.
  const setIn = (path: Array<string>, value: unknown) => {
    const doc = parseDocument(yaml || '{}');
    if (value === undefined) doc.deleteIn(path);
    else doc.setIn(path, doc.createNode(value));
    onYamlChange(doc.toString());
  };

  return (
    <ScrollArea h="calc(100vh - 54px)">
      <Box p="lg">
        <Group justify="space-between" mb="md">
          <Box>
            <Text fw={700} size="lg">{selectedPath || 'trials.yml'}</Text>
            <Text c="dimmed" size="sm">Short fights that unlock traits</Text>
          </Box>
          <Group gap="xs">
            <Badge variant="outline">Hecate</Badge>
            <Badge color={hints.length === 0 ? 'green' : 'red'} variant="light">{hints.length === 0 ? 'valid' : `${hints.length} problems`}</Badge>
          </Group>
        </Group>
        {parsed.error && <Paper p="md" withBorder><Text c="red" fw={700}>YAML could not be parsed.</Text><Text size="sm">{parsed.error}</Text></Paper>}
        {!parsed.error && (
          <Tabs defaultValue="trials" className="centerTabs">
            <Tabs.List>
              <Tabs.Tab value="trials">Trials</Tabs.Tab>
              <Tabs.Tab value="yaml">Raw YAML</Tabs.Tab>
            </Tabs.List>
            {hints.length > 0 && <Alert mt="md" color="red" variant="light" title="Problems">{hints.map((hint) => <Text key={hint} size="sm">{hint}</Text>)}</Alert>}
            <Tabs.Panel value="trials" pt="md">
              <Stack gap="md">
                <Alert variant="light" title="How it works">
                  A quest or event finishes a trial with the action <Code>trait_trial: trial=&lt;id&gt;</Code>. It counts once for the discipline the player is using
                  and pays for one trait of their choice. Destroying a source in the Dead Lands finishes <Code>dead_lands_source</Code> on its own.
                  Which traits a discipline offers is set in Traitlines.
                </Alert>
                {Object.entries(trials).map(([id, trial]) => (
                  <Paper key={id} p="md" withBorder className="slotBox">
                    <Stack gap="sm">
                      <Group justify="space-between">
                        <Group gap="xs"><Badge>{id}</Badge><Text fw={700}>{trial?.name?.en || id}</Text></Group>
                        <Tooltip label="Remove trial"><ActionIcon aria-label="Remove trial" color="red" variant="subtle" disabled={disabled} onClick={() => setIn(['trials', id], undefined)}>✕</ActionIcon></Tooltip>
                      </Group>
                      <SimpleGrid cols={{ base: 1, md: 2 }}>
                        <TextInput label="Name (English)" value={trial?.name?.en ?? ''} disabled={disabled} onChange={(event) => setIn(['trials', id, 'name', 'en'], event.currentTarget.value)} />
                        <TextInput label="Name (German)" value={trial?.name?.de ?? ''} disabled={disabled} onChange={(event) => setIn(['trials', id, 'name', 'de'], event.currentTarget.value)} />
                        <TextInput label="Hint (English)" description="Shown when a player points at the trial." value={trial?.hint?.en ?? ''} disabled={disabled} onChange={(event) => setIn(['trials', id, 'hint', 'en'], event.currentTarget.value)} />
                        <TextInput label="Hint (German)" description="Empty shows the English text." value={trial?.hint?.de ?? ''} disabled={disabled} onChange={(event) => setIn(['trials', id, 'hint', 'de'], event.currentTarget.value)} />
                      </SimpleGrid>
                    </Stack>
                  </Paper>
                ))}
                <Group>
                  <TextInput placeholder="new_trial_id" value={newTrial} disabled={disabled || full} onChange={(event) => setNewTrial(event.currentTarget.value.toLowerCase())}
                    error={newTrial && !ID.test(newTrial) ? 'Lowercase letters, digits and underscores' : newTrial && trials[newTrial] ? 'Already exists' : undefined} />
                  <Button disabled={disabled || full || !ID.test(newTrial) || Boolean(trials[newTrial])} onClick={() => {
                    setIn(['trials', newTrial], { name: { en: newTrial, de: '' }, hint: { en: '', de: '' } });
                    setNewTrial('');
                  }}>Add trial</Button>
                  {full && <Text size="sm" c="dimmed">The trait window has room for {MAX_TRIALS} trials.</Text>}
                </Group>
              </Stack>
            </Tabs.Panel>
            <Tabs.Panel value="yaml" pt="md">
              <RawYamlEditor value={yaml} disabled={disabled} minRows={16} onChange={onYamlChange} />
            </Tabs.Panel>
          </Tabs>
        )}
      </Box>
    </ScrollArea>
  );
}

function validate(trials: Record<string, Data>): string[] {
  const hints: string[] = [];
  const ids = Object.keys(trials);
  if (ids.length === 0) hints.push('At least one trial is needed.');
  if (ids.length > MAX_TRIALS) hints.push(`The trait window shows at most ${MAX_TRIALS} trials.`);
  for (const [id, trial] of Object.entries(trials)) {
    const where = `trials.${id}: `;
    if (!ID.test(id)) hints.push(`${where}the id may only use a-z, 0-9 and _, up to 80 characters.`);
    if (!isMap(trial)) { hints.push(`${where}must be a section.`); continue; }
    if (!String(trial.name?.en ?? '').trim()) hints.push(`${where}needs an English name.`);
    if (!String(trial.hint?.en ?? '').trim()) hints.push(`${where}needs an English hint that tells players where to go.`);
  }
  return hints;
}

function isMap(value: unknown): value is Data {
  return Boolean(value) && typeof value === 'object' && !Array.isArray(value);
}

function parseYaml(yaml: string): { data: Data; error?: string } {
  try {
    const parsed = parseDocument(yaml || '{}').toJS();
    return { data: isMap(parsed) ? parsed : {} };
  } catch (error) {
    return { data: {}, error: error instanceof Error ? error.message : 'Invalid YAML' };
  }
}
