import { NumberInput, SimpleGrid, Stack, Switch, Text, TextInput, Select, Paper } from '@mantine/core';
import { useState } from 'react';
import { asRecord } from '../../lib/values';
import { AddButton, RemoveButton } from '../editor/EditorFrame';
import { PlainTranslationField } from '../fields/TranslationField';
import { PROJECT_EFFECTS } from './projects';

/** The projects of economy.yml: how long they take, and the services helpers choose from. */
export function TownProjects({ data, disabled, setIn, deleteIn }: { data: Record<string, any>; disabled: boolean; setIn: (path: string[], value: unknown) => void; deleteIn: (path: string[]) => void }) {
  const [added, setAdded] = useState('');
  const projects = asRecord(data.projects), services = asRecord(projects.services);
  const number = (key: string, label: string, fallback: number, max: number, description?: string) => <NumberInput label={label} description={description} min={1} max={max} allowDecimal={false} value={Number(projects[key] ?? fallback)}
    disabled={disabled} onChange={(next) => next !== '' && setIn(['projects', key], Number(next))} />;
  return (
    <Stack gap="md">
      <Paper p="md" withBorder className="slotBox">
        <Stack gap="sm">
          <Text size="sm" c="dimmed">Leaders and deputies start a project in a finished building. Its goods are asked for on the contract boards. Whoever delivers votes for one of two services, which is then open to everyone.</Text>
          <Switch label="Towns can start projects" checked={projects.enabled !== false} disabled={disabled} onChange={(event) => setIn(['projects', 'enabled'], event.currentTarget.checked)} />
          <SimpleGrid cols={{ base: 1, md: 2 }}>
            {number('days', 'Days to collect the goods', 14, 60)}
            {number('serviceDays', 'Days the service runs', 7, 60)}
            {number('minimumUnits', 'Least units of goods', 200, 100000, 'All goods of a project together.')}
            <NumberInput label="Share for war track points" description="Part of all goods someone must bring." suffix=" %" min={0} max={100} value={Math.round(Number(projects.minimumShare ?? 0.05) * 1000) / 10} disabled={disabled}
              onChange={(next) => next !== '' && setIn(['projects', 'minimumShare'], Number(next) / 100)} />
          </SimpleGrid>
        </Stack>
      </Paper>
      {Object.entries(services).map(([id, value]) => {
        const service = asRecord(value), effect = PROJECT_EFFECTS[String(service.effect)];
        const set = (key: string, next: unknown) => setIn(['projects', 'services', id, key], next);
        return (
          <Paper key={id} p="md" withBorder className="slotBox">
            <Stack gap="sm">
              <div className="listRow"><Text fw={700}>{service.name?.en || id}</Text><RemoveButton label="Remove service" disabled={disabled} onClick={() => deleteIn(['projects', 'services', id])} /></div>
              <PlainTranslationField label="Name" value={service.name} disabled={disabled} onChange={(language, text) => set('name', { ...asRecord(service.name), [language]: text })} />
              <SimpleGrid cols={{ base: 1, md: 2 }}>
                <Select label="Effect" allowDeselect={false} data={Object.entries(PROJECT_EFFECTS).map(([key, { label }]) => ({ value: key, label }))} value={String(service.effect ?? '')} disabled={disabled} onChange={(next) => next && set('effect', next)} />
                <NumberInput label="Blocks around the place" min={4} max={48} allowDecimal={false} value={Number(service.radius ?? 16)} disabled={disabled} onChange={(next) => next !== '' && set('radius', Number(next))} />
                {effect?.strength && <NumberInput label={effect.strength} suffix=" %" min={1} max={effect.most} value={service.strength == null ? '' : Number(service.strength)} disabled={disabled} onChange={(next) => next !== '' && set('strength', Number(next))} />}
                {service.effect === 'SPEED' && <NumberInput label="Minutes after leaving" min={0} max={120} allowDecimal={false} value={Number(service.minutes ?? 10)} disabled={disabled} onChange={(next) => next !== '' && set('minutes', Number(next))} />}
              </SimpleGrid>
            </Stack>
          </Paper>
        );
      })}
      <div className="listRow">
        <TextInput label="New service" placeholder="kitchen" value={added} disabled={disabled} error={added in services ? 'Already exists' : undefined} onChange={(event) => setAdded(event.currentTarget.value.toLowerCase())} />
        <AddButton disabled={disabled || !/^[a-z][a-z0-9_]{0,47}$/.test(added) || added in services} onClick={() => {
          setIn(['projects', 'services', added], { name: { en: '', de: '' }, icon: 'BELL', effect: 'FOOD', radius: 16 });
          setAdded('');
        }}>Service</AddButton>
      </div>
    </Stack>
  );
}
