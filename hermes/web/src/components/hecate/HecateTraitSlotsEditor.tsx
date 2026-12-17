import { Badge, Box, Button, Group, NumberInput, Paper, Select, SimpleGrid, Stack, Text } from '@mantine/core';
import type { AssetCatalog } from '../../api/types';

type Slot = { level?: number; traits?: string[] };

const SLOTS = [
  { key: 'style', label: 'Style', level: 10, hint: 'Changes how a main skill plays.' },
  { key: 'footwork', label: 'Footwork', level: 14, hint: 'Changes dodging or a movement skill.' },
  { key: 'bond', label: 'Bond', level: 18, hint: 'Links a skill with allies.' }
];

/** Three trait slots with three traits each. Mirrors Traitline.validateTraitSlots. */
export function HecateTraitSlotsEditor({ value, assets, disabled, onChange }: { value: unknown; assets: AssetCatalog; disabled: boolean; onChange: (value: Record<string, Slot> | undefined) => void }) {
  const slots: Record<string, Slot> = value && typeof value === 'object' && !Array.isArray(value) ? value as Record<string, Slot> : {};
  const options = (assets.spellbookTraits ?? []).map((trait) => ({ value: trait.id, label: trait.displayName || trait.label || trait.id }));
  const used = Object.values(slots).flatMap((slot) => slot?.traits ?? []).filter(Boolean);
  const update = (key: string, slot: Slot | undefined) => {
    const next = { ...slots };
    if (slot) next[key] = slot;
    else delete next[key];
    onChange(Object.keys(next).length > 0 ? next : undefined);
  };
  return (
    <Stack gap="xs">
      <Box>
        <Text size="sm" fw={600}>Trait slots</Text>
        <Text size="xs" c="dimmed">Players pick one trait per slot outside combat. The first trait is free, each of the others costs one passed trial.</Text>
      </Box>
      {SLOTS.map(({ key, label, level, hint }) => {
        const slot = slots[key];
        if (!slot) {
          return (
            <Paper key={key} p="sm" withBorder>
              <Group justify="space-between">
                <Text size="sm" c="dimmed">{label}: not used by this discipline</Text>
                <Button size="xs" variant="light" disabled={disabled} onClick={() => update(key, { level, traits: ['', '', ''] })}>Add slot</Button>
              </Group>
            </Paper>
          );
        }
        const traits = [0, 1, 2].map((index) => slot.traits?.[index] ?? '');
        return (
          <Paper key={key} p="sm" withBorder>
            <Group justify="space-between" mb="xs">
              <Group gap="xs"><Badge>{label}</Badge><Text size="xs" c="dimmed">{hint}</Text></Group>
              <Button size="xs" variant="subtle" color="red" disabled={disabled} onClick={() => update(key, undefined)}>Remove slot</Button>
            </Group>
            <SimpleGrid cols={{ base: 1, md: 4 }}>
              <NumberInput label="Opens at level" value={slot.level ?? level} min={1} max={100} allowDecimal={false} disabled={disabled}
                onChange={(next) => update(key, { ...slot, level: Math.max(1, Math.floor(Number(next || 1))) })} />
              {traits.map((trait, index) => {
                const known = !trait || options.some((option) => option.value === trait);
                const error = !trait ? 'Pick a trait' : used.filter((id) => id === trait).length > 1 ? 'Used twice' : undefined;
                return (
                  <Select key={index} label={index === 0 ? 'Free trait' : `Trial trait ${index}`} searchable disabled={disabled} error={error}
                    data={known ? options : [{ value: trait, label: `${trait} (not found)` }, ...options]} value={trait || null}
                    onChange={(next) => update(key, { ...slot, traits: traits.map((old, other) => other === index ? next ?? '' : old) })} />
                );
              })}
            </SimpleGrid>
          </Paper>
        );
      })}
    </Stack>
  );
}
