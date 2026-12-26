import { useMemo } from 'react';
import { Alert, Badge, Box, Group, NumberInput, Paper, ScrollArea, Stack, Switch, Tabs, Text } from '@mantine/core';
import { parseDocument } from 'yaml';
import { RawYamlEditor } from '../fields/RawYamlEditor';

/** Editor for plugins/Factions/hunger.yml. Mirrors Hunger.Settings.validate. */
export function FactionsHungerWorkspace({ selectedPath, yaml, disabled, onYamlChange }: { selectedPath: string; yaml: string; disabled: boolean; onYamlChange: (yaml: string) => void }) {
  const parsed = useMemo(() => parseYaml(yaml), [yaml]);
  const data = parsed.data;
  const hints: string[] = [];
  if (typeof data.rate !== 'number') hints.push('rate must be a number.');
  else if (data.rate < 0 || data.rate > 2) hints.push('rate must be between 0 and 2.');
  if (typeof data.offInWarZones !== 'boolean') hints.push('offInWarZones must be true or false.');
  // Edit through the YAML document so the comments in the file survive.
  const setIn = (path: string[], value: unknown) => {
    const doc = parseDocument(yaml || '{}');
    doc.setIn(path, value);
    onYamlChange(doc.toString());
  };

  return (
    <ScrollArea h="calc(100dvh - var(--app-shell-header-height, 54px))">
      <Box p="lg">
        <Group justify="space-between" mb="md">
          <Box>
            <Text fw={700} size="lg">{selectedPath || 'hunger.yml'}</Text>
            <Text c="dimmed" size="sm">How fast players get hungry</Text>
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
                <Paper p="md" withBorder className="slotBox">
                  <Stack gap="md">
                    <NumberInput label="Hunger rate" description="Share of the normal hunger from sprinting, fighting and healing. 100% is normal Minecraft, 0% turns hunger off everywhere." suffix="%"
                      value={Math.round(Number(data.rate ?? 0) * 100)} min={0} max={200} step={5} allowDecimal={false} disabled={disabled} maw={420}
                      onChange={(value) => setIn(['rate'], Math.round(Number(value || 0)) / 100)} />
                    <Switch label="No hunger in war zones" description="Players do not get hungry or starve in war zones and in the capital." checked={data.offInWarZones === true} disabled={disabled}
                      onChange={(event) => setIn(['offInWarZones'], event.currentTarget.checked)} />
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

function parseYaml(yaml: string): { data: Record<string, any>; error?: string } {
  try {
    const parsed = parseDocument(yaml || '{}').toJS();
    return { data: parsed && typeof parsed === 'object' && !Array.isArray(parsed) ? parsed : {} };
  } catch (error) {
    return { data: {}, error: error instanceof Error ? error.message : 'Invalid YAML' };
  }
}
