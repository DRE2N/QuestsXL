import { useMemo } from 'react';
import { Alert, Badge, Box, Group, Paper, ScrollArea, SimpleGrid, Stack, Tabs, Text, TextInput } from '@mantine/core';
import { parseDocument } from 'yaml';
import { MAX_TITLE_LENGTH, TITLE_LEVELS, validateTitles } from '../../model/factionTitles';
import { RawYamlEditor } from '../fields/RawYamlEditor';

const ALLIANCES: Record<string, string> = { '0': 'Holy Covenant', '1': 'Confederation of the Exalted', '2': 'League of the Free Peoples', default: 'Everyone else' };
const LEVELS: Record<string, string> = { hamlet: 'Level 1: Hamlet', village: 'Level 2: Village', town: 'Level 3: Town', city: 'Level 4: City', metropolis: 'Level 5: Metropolis' };

/** Editor for plugins/Factions/titles.yml: what factions and their members are called in each alliance. */
export function FactionsTitlesWorkspace({ selectedPath, yaml, disabled, onYamlChange }: { selectedPath: string; yaml: string; disabled: boolean; onYamlChange: (yaml: string) => void }) {
  const parsed = useMemo(() => parseYaml(yaml), [yaml]);
  const data = parsed.data;
  const hints = validateTitles(data);
  const alliances: Record<string, any> = data.alliances && typeof data.alliances === 'object' && !Array.isArray(data.alliances) ? data.alliances : {};
  // Edit through the YAML document so the comments in the file survive.
  const setIn = (path: string[], value: unknown) => {
    const doc = parseDocument(yaml || '{}');
    doc.setIn(path, value);
    onYamlChange(doc.toString());
  };
  const title = (alliance: string, path: string[], label: string) => (
    <SimpleGrid cols={2} key={path.join('.')}>
      {(['en', 'de'] as const).map((language) => (
        <TextInput key={language} label={`${label} (${language === 'en' ? 'English' : 'German'})`} maxLength={MAX_TITLE_LENGTH} disabled={disabled}
          value={String([...path, language].reduce((value: any, key) => value?.[key], alliances[alliance]) ?? '')}
          onChange={(event) => setIn(['alliances', alliance, ...path, language], event.currentTarget.value)} />
      ))}
    </SimpleGrid>
  );

  return (
    <ScrollArea h="calc(100vh - 54px)">
      <Box p="lg">
        <Group justify="space-between" mb="md">
          <Box>
            <Text fw={700} size="lg">{selectedPath || 'titles.yml'}</Text>
            <Text c="dimmed" size="sm">Titles of factions and their members in each alliance</Text>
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
                <Alert variant="light" title="How it works">A faction and its leader get the titles of the faction's level, officers and members keep theirs. They show in /f show, on faction and player names in chat and when a faction reaches a new level.</Alert>
                <Tabs defaultValue={Object.keys(alliances)[0]}>
                  <Tabs.List>
                    {Object.keys(alliances).map((id) => <Tabs.Tab key={id} value={id}>{ALLIANCES[id] ?? `Alliance ${id}`}</Tabs.Tab>)}
                  </Tabs.List>
                  {Object.keys(alliances).map((id) => (
                    <Tabs.Panel key={id} value={id} pt="md">
                      <Stack gap="md">
                        <Paper p="md" withBorder className="slotBox">
                          <Stack gap="sm">
                            <Text fw={700}>At every level</Text>
                            {title(id, ['officer'], 'Officer')}
                            {title(id, ['member'], 'Member')}
                          </Stack>
                        </Paper>
                        {TITLE_LEVELS.map((level) => (
                          <Paper key={level} p="md" withBorder className="slotBox">
                            <Stack gap="sm">
                              <Text fw={700}>{LEVELS[level]}</Text>
                              {title(id, ['levels', level, 'faction'], 'Faction')}
                              {title(id, ['levels', level, 'leader'], 'Leader')}
                            </Stack>
                          </Paper>
                        ))}
                      </Stack>
                    </Tabs.Panel>
                  ))}
                </Tabs>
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

function parseYaml(yaml: string): { data: Record<string, any>; error?: string } {
  try {
    const parsed = parseDocument(yaml || '{}').toJS();
    return { data: parsed && typeof parsed === 'object' && !Array.isArray(parsed) ? parsed : {} };
  } catch (error) {
    return { data: {}, error: error instanceof Error ? error.message : 'Invalid YAML' };
  }
}
