import { Badge, Box, Button, Group, Paper, ScrollArea, Stack, Text } from '@mantine/core';
import type { Catalog, ComponentEntry, QxlDocument } from '../../api/types';
import type { UsedBy } from '../../model/editBuffers';
import { collectUsedTypes } from '../../model/qxlDocument';

export function UsedFeaturesPanel({ doc, catalog, usedBy, onOpen }: { doc: QxlDocument; catalog: Catalog; usedBy: UsedBy[]; onOpen: (type: string, path: string) => void }) {
  const known = new Map<string, ComponentEntry>();
  [...catalog.actions, ...catalog.objectives, ...catalog.conditions].forEach((entry) => known.set(entry.id, entry));
  const used = Array.from(collectUsedTypes(doc)).sort();
  return (
    <ScrollArea h="calc(100vh - 98px)">
      <Stack p="sm">
        <Text fw={600}>Files that use this one</Text>
        {usedBy.length === 0 && <Text size="sm" c="dimmed">No other file refers to it.</Text>}
        {usedBy.map((use) => {
          const slash = use.source.indexOf('/');
          return <Button key={use.source} variant="subtle" size="compact-sm" justify="flex-start" disabled={slash < 0}
            onClick={() => onOpen(use.source.slice(0, slash), use.source.slice(slash + 1))}>{use.source}</Button>;
        })}
        <Text fw={600} mt="sm">Building blocks in this file</Text>
        {used.map((id) => {
          const entry = known.get(id);
          return (
            <Paper key={id} p="sm" withBorder>
              <Group justify="space-between" align="start">
                <Box>
                  <Group gap="xs"><Text fw={600}>{id}</Text><Badge size="xs" color={entry ? 'green' : 'yellow'} variant="light">{entry ? 'catalog' : 'custom'}</Badge></Group>
                  <Text size="xs" c="dimmed">{entry?.description || 'Detected from YAML. Available as a generic type block.'}</Text>
                </Box>
              </Group>
            </Paper>
          );
        })}
        {used.length === 0 && <Text c="dimmed">No component type declarations found.</Text>}
      </Stack>
    </ScrollArea>
  );
}

