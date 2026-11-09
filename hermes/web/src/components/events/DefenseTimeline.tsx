import { Badge, Group, Stack, Table, Text } from '@mantine/core';
import type { DefensePlan, DefenseSpawn } from './eventAuthoringTypes';

function roster(spawns: DefenseSpawn[]) {
  const counts = new Map<string, number>();
  for (const spawn of spawns) {
    const label = spawn.level < 0 ? spawn.mob : `${spawn.mob} (Lv. ${spawn.level})`;
    counts.set(label, (counts.get(label) ?? 0) + 1);
  }
  return Array.from(counts, ([name, count]) => `${count} × ${name}`).join(', ');
}

export function DefenseTimeline({ plan }: { plan: DefensePlan }) {
  return <Stack gap="xs">
    <Group>
      <Badge variant="light">Seed {plan.seed}</Badge>
      <Text size="sm">{plan.killGoal} required kills · {plan.deadlineSeconds}s deadline · Fail at {plan.lossLimit} defender losses</Text>
    </Group>
    <Text size="sm">Defenders at start · {roster(plan.defenders)} · {Array.from(new Set(plan.defenders.map((spawn) => spawn.point))).join(', ')}</Text>
    <Table.ScrollContainer minWidth={480}>
      <Table striped withTableBorder>
        <Table.Caption>Planned waves for seed {plan.seed}</Table.Caption>
        <Table.Thead><Table.Tr><Table.Th>Wave</Table.Th><Table.Th>Time</Table.Th><Table.Th>Approach</Table.Th><Table.Th>Attackers</Table.Th></Table.Tr></Table.Thead>
        <Table.Tbody>{plan.waves.map((wave, index) => <Table.Tr key={wave.atSeconds}>
          <Table.Td>{index + 1}</Table.Td><Table.Td>{wave.atSeconds}s</Table.Td>
          <Table.Td>{wave.attackers[0]?.point}</Table.Td><Table.Td>{roster(wave.attackers)}</Table.Td>
        </Table.Tr>)}</Table.Tbody>
      </Table>
    </Table.ScrollContainer>
  </Stack>;
}
