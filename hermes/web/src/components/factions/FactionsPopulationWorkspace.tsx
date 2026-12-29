import { useMemo } from 'react';
import { Alert, Badge, Box, Group, NumberInput, Paper, ScrollArea, SimpleGrid, Stack, Tabs, Text, TextInput, Title, Textarea } from '@mantine/core';
import { parseDocument } from 'yaml';
import { RawYamlEditor } from '../fields/RawYamlEditor';

type Data = Record<string, any>;
type Field = { path: string[]; label: string; help: string; min: number; max: number; decimal?: boolean; step?: number };

const SECTIONS: Array<{ title: string; help: string; fields: Field[] }> = [
  {
    title: 'Active population',
    help: 'How the chooser counts players per alliance. Shown to everyone choosing or switching.',
    fields: [
      { path: ['activeDays'], label: 'Active window (days)', help: 'Players count as active if they were online within this many days.', min: 1, max: 90 },
      { path: ['minActivePlayers'], label: 'Minimum players', help: 'Below this many active players in total, no alliance is marked smallest or crowded.', min: 0, max: 10000 },
      { path: ['dominantShare'], label: 'Crowded share', help: 'Above this share of active players an alliance is marked crowded and joining shows a warning. 0.40 = 40%.', min: 0.34, max: 1, decimal: true, step: 0.01 }
    ]
  },
  {
    title: 'Recruit bonus',
    help: 'Granted once per player for joining the clearly smallest alliance. Switching away ends it.',
    fields: [
      { path: ['recruit', 'days'], label: 'Duration (days)', help: 'How long the recruit status lasts.', min: 0, max: 90 },
      { path: ['recruit', 'vaultBonus'], label: 'Vault bonus', help: 'Extra chronicle vault progress while the bonus lasts. 0.5 = +50%.', min: 0, max: 5, decimal: true, step: 0.05 }
    ]
  }
];
const ALLIANCES = [{ id: '0', name: 'Heiliger Bund' }, { id: '1', name: 'Konföderation der Erhabenen' }, { id: '2', name: 'Liga der freien Völker' }];
const LANGUAGES = [{ id: 'de', name: 'German' }, { id: 'en', name: 'English' }];
const FIELDS = SECTIONS.flatMap((section) => section.fields);

/**
 * Editor for plugins/Factions/war/population.yml: alliance join balancing. Mirrors PopulationConfig.validate.
 */
export function FactionsPopulationWorkspace({ selectedPath, yaml, disabled, onYamlChange }: { selectedPath: string; yaml: string; disabled: boolean; onYamlChange: (yaml: string) => void }) {
  const parsed = useMemo(() => parseYaml(yaml), [yaml]);
  const data = parsed.data;
  const hints = validate(data);

  // Edit through the YAML document so the comments in the file survive.
  const setIn = (path: Array<string | number>, value: unknown) => {
    const doc = parseDocument(yaml || '{}');
    // The file may write the alliance number as a number, which would not match a text key
    const keys = path[0] === 'alliances' && doc.hasIn(['alliances', Number(path[1])]) ? ['alliances', Number(path[1]), ...path.slice(2)] : path;
    doc.setIn(keys, doc.createNode(value));
    onYamlChange(doc.toString());
  };
  const commands: string[] = Array.isArray(get(data, ['recruit', 'commands'])) ? (get(data, ['recruit', 'commands']) as unknown[]).map(String) : [];

  return (
    <ScrollArea h="calc(100dvh - var(--app-shell-header-height, 54px))">
      <Box p="lg">
        <Group justify="space-between" mb="md">
          <Box>
            <Title order={2}>{selectedPath || 'population.yml'}</Title>
            <Text c="dimmed" size="sm">Alliance window and recruit bonus</Text>
          </Box>
          <Group gap="xs">
            <Badge variant="outline">Factions</Badge>
            <Badge color={hints.length === 0 ? 'green' : 'red'} variant="light">{hints.length === 0 ? 'valid' : `${hints.length} problems`}</Badge>
          </Group>
        </Group>
        {parsed.error && <Paper p="md" withBorder><Text c="red" fw={700}>YAML could not be parsed.</Text><Text size="sm">{parsed.error}</Text></Paper>}
        {!parsed.error && (
          <Tabs defaultValue="editor" className="centerTabs">
            <Tabs.List>
              <Tabs.Tab value="editor">Editor</Tabs.Tab>
              <Tabs.Tab value="yaml">Raw YAML</Tabs.Tab>
            </Tabs.List>
            <Tabs.Panel value="editor" pt="md">
              <Stack gap="md">
                {hints.length > 0 && <Alert color="red" variant="light" title="Problems">{hints.map((hint) => <Text key={hint} size="sm">{hint}</Text>)}</Alert>}
                <Alert variant="light" title="How it works">New players choose their alliance in the tutorial. The envoys there and /f alliance choose open a window that shows all three next to each other. The clearly smallest alliance offers the recruit bonus; a crowded one asks for confirmation. Players may switch freely until they swear an oath to their first faction. The cooldown after that is a technical setting in config.yml.</Alert>
                {SECTIONS.map((section) => (
                  <Paper key={section.title} p="md" withBorder className="slotBox">
                    <Stack gap="sm">
                      <Text fw={700}>{section.title}</Text>
                      <Text size="sm" c="dimmed">{section.help}</Text>
                      <SimpleGrid cols={{ base: 1, md: 3 }}>
                        {section.fields.map((field) => (
                          <NumberInput key={field.path.join('.')} label={field.label} description={field.help} value={Number(get(data, field.path) ?? 0)}
                            min={field.min} max={field.max} step={field.step ?? 1} decimalScale={field.decimal ? 2 : 0} allowDecimal={!!field.decimal} disabled={disabled}
                            onChange={(value) => {
                              const number = Number(value || 0);
                              setIn(field.path, field.decimal ? Math.round(number * 100) / 100 : Math.floor(number));
                            }} />
                        ))}
                      </SimpleGrid>
                      {section.title === 'Recruit bonus' && (
                        <Textarea label="Commands on grant" description="Console commands run once when the bonus is granted, one per line. %player% is replaced with the player name." autosize minRows={3}
                          value={commands.join('\n')} disabled={disabled}
                          onChange={(event) => setIn(['recruit', 'commands'], event.currentTarget.value.split('\n').map((line) => line.trim()).filter((line) => line.length > 0))} />
                      )}
                    </Stack>
                  </Paper>
                ))}
                <Paper p="md" withBorder className="slotBox">
                  <Stack gap="sm">
                    <Text fw={700}>Alliance window</Text>
                    <Text size="sm" c="dimmed">What new players read about each alliance. The start is only a text, the place itself is the location tutorial_exit.</Text>
                    <SimpleGrid cols={{ base: 1, md: 3 }}>
                      {ALLIANCES.map((alliance) => (
                        <Stack key={alliance.id} gap="xs">
                          <Text fw={600} size="sm">{alliance.name}</Text>
                          {LANGUAGES.map((language) => (
                            <Textarea key={language.id} label={`Description, ${language.name}`} description="Up to about 110 characters" autosize minRows={3} disabled={disabled}
                              value={String(get(data, ['alliances', alliance.id, 'about', language.id]) ?? '')}
                              onChange={(event) => setIn(['alliances', alliance.id, 'about', language.id], event.currentTarget.value.replace(/\n/g, ' '))} />
                          ))}
                          {LANGUAGES.map((language) => (
                            <TextInput key={language.id} label={`Start, ${language.name}`} disabled={disabled}
                              value={String(get(data, ['alliances', alliance.id, 'start', language.id]) ?? '')}
                              onChange={(event) => setIn(['alliances', alliance.id, 'start', language.id], event.currentTarget.value)} />
                          ))}
                        </Stack>
                      ))}
                    </SimpleGrid>
                  </Stack>
                </Paper>
              </Stack>
            </Tabs.Panel>
            <Tabs.Panel value="yaml" pt="md">
              <RawYamlEditor value={yaml} disabled={disabled} minRows={32} onChange={onYamlChange} />
            </Tabs.Panel>
          </Tabs>
        )}
      </Box>
    </ScrollArea>
  );
}

function validate(data: Data): string[] {
  const hints: string[] = [];
  for (const field of FIELDS) {
    const path = field.path.join('.');
    const raw = get(data, field.path);
    if (raw === undefined) { hints.push(`Missing '${path}'.`); continue; }
    const value = Number(raw);
    if (typeof raw !== 'number' || !Number.isFinite(value) || (!field.decimal && !Number.isInteger(value))) { hints.push(`${path} must be ${field.decimal ? 'a number' : 'a whole number'}.`); continue; }
    if (value < field.min || value > field.max) hints.push(`${path} must be between ${field.min} and ${field.max}.`);
  }
  const commands = get(data, ['recruit', 'commands']);
  if (commands !== undefined && !Array.isArray(commands)) hints.push('recruit.commands must be a list of commands.');
  const alliances = get(data, ['alliances']);
  if (alliances && typeof alliances === 'object') {
    for (const id of Object.keys(alliances)) {
      if (!/^\d{1,4}$/.test(id)) hints.push(`alliances.${id}: use the number of the alliance.`);
      for (const text of ['about', 'start']) for (const language of ['en', 'de']) {
        if (!String(get(data, ['alliances', id, text, language]) ?? '').trim()) hints.push(`Missing 'alliances.${id}.${text}.${language}'.`);
      }
    }
  }
  return hints;
}

function get(data: Data, path: string[]): unknown {
  let current: any = data;
  for (const key of path) {
    if (!current || typeof current !== 'object') return undefined;
    current = current[key];
  }
  return current;
}

function parseYaml(yaml: string): { data: Data; error?: string } {
  try {
    const parsed = parseDocument(yaml || '{}').toJS();
    return { data: parsed && typeof parsed === 'object' && !Array.isArray(parsed) ? parsed : {} };
  } catch (error) {
    return { data: {}, error: error instanceof Error ? error.message : 'Invalid YAML' };
  }
}
