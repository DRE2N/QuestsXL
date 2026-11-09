import { useState } from 'react';
import { Alert, Button, Checkbox, Divider, MultiSelect, NumberInput, Select, SimpleGrid, Stack, Text, TextInput } from '@mantine/core';
import { stringify } from 'yaml';
import type { AssetCatalog, AssetOption } from '../../api/types';
import { EventDryRun } from './EventDryRun';

type NumberValue = number | string;

const defaults = {
  range: 64,
  cooldown: 600,
  waves: 4,
  firstWaveSeconds: 5,
  intervalSeconds: 15,
  deadlineSeconds: 90,
  minPerWave: 3,
  maxPerWave: 5,
  minLevel: 5,
  maxLevel: 6,
  defenderCount: 3,
  lossLimit: 2,
  baseCurrency: 50,
  baseXp: 100,
  bonusThreshold: 3,
  bonusCurrency: 100,
  bonusXp: 150
};
type NumericField = keyof typeof defaults;

const fields: { key: NumericField; label: string; min: number; max: number }[] = [
  { key: 'range', label: 'Event range (blocks)', min: 8, max: 128 },
  { key: 'cooldown', label: 'Cooldown (seconds)', min: 0, max: 86400 },
  { key: 'waves', label: 'Wave count', min: 1, max: 16 },
  { key: 'firstWaveSeconds', label: 'First wave (seconds)', min: 0, max: 300 },
  { key: 'intervalSeconds', label: 'Time between waves (seconds)', min: 1, max: 300 },
  { key: 'deadlineSeconds', label: 'Deadline (seconds)', min: 1, max: 900 },
  { key: 'minPerWave', label: 'Minimum attackers per wave', min: 1, max: 24 },
  { key: 'maxPerWave', label: 'Maximum attackers per wave', min: 1, max: 24 },
  { key: 'minLevel', label: 'Minimum attacker level', min: 1, max: 100 },
  { key: 'maxLevel', label: 'Maximum attacker level', min: 1, max: 100 },
  { key: 'defenderCount', label: 'Defenders', min: 1, max: 24 },
  { key: 'lossLimit', label: 'Defender losses that trigger failure', min: 1, max: 24 },
  { key: 'baseCurrency', label: 'Base Herone', min: 0, max: 1000000 },
  { key: 'baseXp', label: 'Base character XP', min: 0, max: 1000000 },
  { key: 'bonusThreshold', label: 'Higher tier participation', min: 2, max: 128 },
  { key: 'bonusCurrency', label: 'Higher tier Herone', min: 0, max: 1000000 },
  { key: 'bonusXp', label: 'Higher tier character XP', min: 0, max: 1000000 }
];

function options(assets: AssetOption[] = []) {
  return assets.map(({ id, label }) => ({ value: id, label: label && label !== id ? `${label} (${id})` : id }));
}

function reward(currency: number, xp: number) {
  return [
    ...(currency > 0 ? [{ type: 'give_currency', currency: 'herone', amount: currency }] : []),
    ...(xp > 0 ? [{ type: 'give_currency', currency: 'xp_character', amount: xp }] : [])
  ].map((action, index) => [`reward_${index + 1}`, action] as const);
}

export function TimedDefenseWizard({ path, assets, pathError, onCreate }: {
  path: string;
  assets: AssetCatalog;
  pathError?: string;
  onCreate: (yaml: string) => void;
}) {
  const [name, setName] = useState('');
  const [center, setCenter] = useState<string | null>(null);
  const [attackers, setAttackers] = useState<string[]>([]);
  const [approaches, setApproaches] = useState<string[]>([]);
  const [defenders, setDefenders] = useState<string[]>([]);
  const [defensePoints, setDefensePoints] = useState<string[]>([]);
  const [rally, setRally] = useState<string | null>(null);
  const [success, setSuccess] = useState<string | null>(null);
  const [failure, setFailure] = useState<string | null>(null);
  const [autoStart, setAutoStart] = useState(true);
  const [profile, setProfile] = useState('tiered');
  const [seed, setSeed] = useState<NumberValue>('');
  const [numbers, setNumbers] = useState<Record<NumericField, NumberValue>>(defaults);

  const locations = options(assets.namedLocations?.filter((location) => location.set));
  const mobs = options(assets.mobs);
  const events = options(assets.events);
  const numberField = ({ key, label, min, max }: typeof fields[number]) =>
    <NumberInput key={key} label={label} min={min} max={max} allowDecimal={false}
      value={numbers[key]} onChange={(value) => setNumbers((current) => ({ ...current, [key]: value }))} required />;

  const n = Object.fromEntries(Object.entries(numbers).map(([key, value]) => [key, Number(value)])) as Record<NumericField, number>;
  const relevantFields = fields.slice(0, profile === 'none' ? 12 : profile === 'single' ? 14 : fields.length);
  const numericError = relevantFields.find(({ key, min, max }) =>
    numbers[key] === '' || !Number.isInteger(n[key]) || n[key] < min || n[key] > max);
  const finalWave = n.firstWaveSeconds + (n.waves - 1) * n.intervalSeconds;
  let error = '';
  if (numericError) error = `${numericError.label} must be a whole number from ${numericError.min} to ${numericError.max}.`;
  else if (n.maxPerWave < n.minPerWave || n.maxLevel < n.minLevel) error = 'Each maximum must be at least its minimum.';
  else if (n.waves * n.maxPerWave > 128) error = 'The maximum total is 128 attackers.';
  else if (n.lossLimit > n.defenderCount) error = 'The loss limit cannot exceed the defender count.';
  else if (finalWave >= n.deadlineSeconds) error = `The last wave at ${finalWave}s must arrive before the deadline.`;
  else if (profile === 'tiered' && n.bonusThreshold > n.waves * n.maxPerWave) error = 'The higher reward tier exceeds the maximum kill budget.';
  else if (seed !== '' && (!Number.isInteger(Number(seed)) || Number(seed) < -2147483648 || Number(seed) > 2147483647)) {
    error = 'Enter a signed 32-bit integer for the fixed seed.';
  }

  const ready = Boolean(!error && !pathError && path && name.trim() && center && attackers.length && approaches.length
    && defenders.length && defensePoints.length);
  const rewards = profile === 'none' ? {} : {
    1: Object.fromEntries(reward(n.baseCurrency, n.baseXp)),
    ...(profile === 'tiered' ? { [n.bonusThreshold]: Object.fromEntries(reward(n.bonusCurrency, n.bonusXp)) } : {})
  };
  const followup = (event: string) => ({ next: { type: 'start_event', event } });
  const yaml = ready ? stringify({
    displayName: name.trim(),
    startLocation: { ref: center },
    range: n.range,
    cooldown: n.cooldown,
    autoStart,
    ...(profile === 'none' ? {} : { giveAllRewards: false, rewards }),
    ...(success ? { onFinish: followup(success) } : {}),
    ...(failure ? { onFail: followup(failure) } : {}),
    stages: {
      0: {
        objectives: {
          defense: {
            type: 'timed_defense',
            attackers, approaches, defenders, defensePoints,
            ...(rally ? { rallyPoint: rally } : {}),
            waves: n.waves, firstWaveSeconds: n.firstWaveSeconds, intervalSeconds: n.intervalSeconds,
            deadlineSeconds: n.deadlineSeconds, minPerWave: n.minPerWave, maxPerWave: n.maxPerWave,
            minLevel: n.minLevel, maxLevel: n.maxLevel,
            defenderCount: n.defenderCount, lossLimit: n.lossLimit,
            ...(seed === '' ? {} : { seed: Number(seed) })
          }
        }
      }
    }
  }) : '';

  return <Stack gap="md">
    <Text size="sm">Defeat every scheduled attacker before the deadline while keeping defender losses below the limit.</Text>
    <TextInput label="Event name" value={name} onChange={(event) => setName(event.currentTarget.value)} required />
    <SimpleGrid cols={{ base: 1, sm: 2 }}>
      <Select label="Event center" data={locations} value={center} onChange={setCenter} searchable required
        description="Capture named locations in the game first." />
      <Select label="Attacker rally point" data={locations} value={rally} onChange={setRally} searchable clearable
        description="Optional home destination for incoming attackers." />
      <MultiSelect label="Attacker roster" data={mobs} value={attackers} onChange={setAttackers} maxValues={32} searchable required />
      <MultiSelect label="Approved attacker approaches" data={locations} value={approaches} onChange={setApproaches} maxValues={32} searchable required />
      <MultiSelect label="Defender roster" data={mobs} value={defenders} onChange={setDefenders} maxValues={32} searchable required />
      <MultiSelect label="Defender positions" data={locations} value={defensePoints} onChange={setDefensePoints} maxValues={32} searchable required />
      {fields.slice(0, 12).map(numberField)}
    </SimpleGrid>
    <Divider label="Variation and outcomes" />
    <Checkbox label="Start when players approach" description="Turn off for a defense started by another event or an administrator."
      checked={autoStart} onChange={(event) => setAutoStart(event.currentTarget.checked)} />
    <SimpleGrid cols={{ base: 1, sm: 2 }}>
      <Select label="Follow-up on success" data={events} value={success} onChange={setSuccess} searchable clearable />
      <Select label="Follow-up on failure" data={events} value={failure} onChange={setFailure} searchable clearable />
      <NumberInput label="Fixed seed" description="Optional. Leave blank to vary each run." min={-2147483648} max={2147483647}
        allowDecimal={false} value={seed} onChange={setSeed} />
      <Select label="Reward profile" data={[{ value: 'tiered', label: 'Two participation tiers' },
        { value: 'single', label: 'One participation tier' }, { value: 'none', label: 'No rewards yet' }]}
        value={profile} onChange={(value) => setProfile(value ?? 'none')} allowDeselect={false} />
      {relevantFields.slice(12).map(numberField)}
    </SimpleGrid>
    {error && <Alert color="red" role="alert">{error}</Alert>}
    {ready && <Text size="sm">Kill budget {n.waves * n.minPerWave}–{n.waves * n.maxPerWave} · Last wave at {finalWave}s</Text>}
    <EventDryRun path={path} yaml={yaml} />
    <Button disabled={!ready} onClick={() => onCreate(yaml)}>Create editable draft</Button>
  </Stack>;
}
