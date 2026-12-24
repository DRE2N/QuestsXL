import { useState } from 'react';
import { Alert, NumberInput, Stack, Text } from '@mantine/core';
import { useSimulation } from '../simulation/useSimulation';
import type { PlannedDefense } from './eventAuthoringTypes';
import { DefenseTimeline } from './DefenseTimeline';

/** The waves a timed defense draws for a seed. */
export function PlannedWaves({ path, yaml }: { path: string; yaml: string }) {
  const [seed, setSeed] = useState<number>();
  const { result, error } = useSimulation({ type: 'events', path, yaml, players: 3, seed });
  return (
    <Stack gap="sm">
      <SeedInput value={seed} onChange={setSeed} />
      {error && <Alert color="red" role="alert">{error}</Alert>}
      {result && <DefenseList defenses={result.defenses} />}
    </Stack>
  );
}

export function SeedInput({ value, onChange }: { value?: number; onChange: (seed?: number) => void }) {
  return <NumberInput label="Try another seed" placeholder="Fixed seed, or 0" maw={220} min={-2147483648} max={2147483647} allowDecimal={false} value={value ?? ''}
    onChange={(next) => onChange(typeof next === 'number' ? next : undefined)} />;
}

export function DefenseList({ defenses }: { defenses: PlannedDefense[] }) {
  return defenses.map((defense) => (
    <Stack key={defense.path} gap="xs">
      <Text size="sm">{defense.minimumKills} to {defense.maximumKills} kills are possible. {defense.fixedSeed ? 'Every run has the same waves.' : 'Every run draws new waves.'}</Text>
      <DefenseTimeline plan={defense.plan} />
    </Stack>
  ));
}
