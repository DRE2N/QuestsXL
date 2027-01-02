import { useMemo } from 'react';
import { Alert, Badge, Box, Group, NumberInput, Paper, ScrollArea, SegmentedControl, SimpleGrid, Stack, Switch, Tabs, Text, Title } from '@mantine/core';
import { parseDocument } from 'yaml';
import { RawYamlEditor } from '../fields/RawYamlEditor';

type Data = Record<string, any>;
type Field = { path: string[]; label: string; help: string; min: number; max: number; decimal?: boolean; step?: number; fallback?: number };

const SECTIONS: Array<{ title: string; help: string; fields: Field[] }> = [
  {
    title: 'Ultimate',
    help: 'Every discipline has one ultimate. It sits on the first hotbar slot after the discipline skills and is chosen per traitline. Before it fires, everyone nearby hears a windup and sees a particle ring.',
    fields: [
      { path: ['ultimate', 'windupTicks'], label: 'Windup (ticks)', help: 'Delay before the ultimate fires. 20 ticks = 1 second; 0 fires instantly.', min: 0, max: 40 },
      { path: ['ultimate', 'cooldownSeconds'], label: 'Shared minimum cooldown (s)', help: 'Applies to every ultimate; a longer cooldown of the skill itself still wins. 0 turns it off.', min: 0, max: 600 },
      { path: ['ultimate', 'telegraphRadius'], label: 'Telegraph radius (blocks)', help: 'Players within this range hear the windup.', min: 4, max: 96 }
    ]
  },
  {
    title: 'Input',
    help: 'Dodging only works in combat mode, and not while stunned or feared.',
    fields: [
      { path: ['dodge', 'doubleTapMillis'], label: 'Default double-tap window (ms)', help: 'Maximum time between the two taps, unless the player chose their own.', min: 100, max: 600, step: 10 }
    ]
  },
  {
    title: 'Endurance',
    help: 'Shown as pips next to the energy bar, one per dodge. Entering combat mode starts full.',
    fields: [
      { path: ['dodge', 'endurance', 'max'], label: 'Maximum', help: 'Endurance pool.', min: 10, max: 1000 },
      { path: ['dodge', 'endurance', 'regenPerSecond'], label: 'Regeneration per second', help: 'Refill rate.', min: 0, max: 100, decimal: true, step: 0.5 },
      { path: ['dodge', 'cost'], label: 'Cost per dodge', help: 'Must not exceed the maximum. Maximum ÷ cost = pips.', min: 1, max: 1000 }
    ]
  },
  {
    title: 'Roll',
    help: 'Direction follows the held movement keys, backwards if none are held.',
    fields: [
      { path: ['dodge', 'evadeTicks'], label: 'Evade window (ticks)', help: 'Entity damage and negative effects are ignored for this long. 20 ticks = 1 second.', min: 1, max: 40 },
      { path: ['dodge', 'skill', 'evadeTicks'], label: 'Evade window of dashes (ticks)', help: 'For skills that count as a dodge, such as Blade Dash of the Cutthroat.', min: 0, max: 40, fallback: 6 },
      { path: ['dodge', 'skill', 'gapTicks'], label: 'Gap between dashes that evade (ticks)', help: 'Earlier dashes still move, but do not avoid hits.', min: 0, max: 400, fallback: 40 },
      { path: ['dodge', 'cooldownTicks'], label: 'Minimum gap (ticks)', help: 'Ticks between two dodges.', min: 0, max: 100 },
      { path: ['dodge', 'strength'], label: 'Speed', help: 'Horizontal speed of the roll.', min: 0, max: 3, decimal: true, step: 0.05 },
      { path: ['dodge', 'lift'], label: 'Lift', help: 'Upward speed when dodging from the ground.', min: 0, max: 1, decimal: true, step: 0.05 }
    ]
  },
  {
    title: 'Combat flow',
    help: 'How forgiving and fluid fighting feels. A readied hit counts as fully charged.',
    fields: [
      { path: ['flow', 'inputBufferMillis'], label: 'Early press window (ms)', help: 'A skill pressed this long before its cooldown ends is cast as soon as it is ready. 0 turns it off.', min: 0, max: 500, step: 10, fallback: 250 },
      { path: ['flow', 'swingCancelGapTicks'], label: 'Gap between readied hits (ticks)', help: 'How often a dodge or dash can ready the weapon. 20 ticks = 1 second.', min: 0, max: 200, fallback: 40 },
      { path: ['flow', 'swingCancelWindowTicks'], label: 'Time to use it (ticks)', help: 'How long the readied hit stays available.', min: 5, max: 60, fallback: 20 }
    ]
  },
  {
    title: 'Players against players',
    help: 'Only counts when a player hits another player. Mobs are not affected, not even when they use skills of players.',
    fields: [
      { path: ['pvp', 'damageMultiplier'], label: 'Damage multiplier', help: 'All damage is multiplied with this: weapon, skills, projectiles and bleeding. Healing during such a fight too. 1 changes nothing, lower makes fights longer.', min: 0.1, max: 2, decimal: true, step: 0.05, fallback: 0.6 }
    ]
  },
  {
    title: 'Combat feel',
    help: 'Help for melee skills, slow connections, and what combos give.',
    fields: [
      { path: ['feel', 'aimStep'], label: 'Step towards enemies (blocks)', help: 'Melee skills carry the player to an enemy just out of reach. Half of it against players.', min: 0, max: 3, decimal: true, step: 0.25, fallback: 1.5 },
      { path: ['feel', 'aimTurnDegrees'], label: 'Turn of a blow (degrees)', help: 'How far a blow turns towards an enemy it would just miss. A third of it against players.', min: 0, max: 45, decimal: true, fallback: 15 },
      { path: ['feel', 'rewindMillis'], label: 'Slow connections (ms)', help: 'Skills hit players where the attacker saw them, up to this far back. 0 turns it off.', min: 0, max: 300, step: 50, fallback: 150 },
      { path: ['feel', 'windupDodgeCost'], label: 'Cooldown after a broken-off skill', help: 'Share that stays when a dodge ends a long windup. 1 = the whole cooldown.', min: 0, max: 1, decimal: true, step: 0.1, fallback: 0.5 },
      { path: ['feel', 'finisherBonus'], label: 'Finisher bonus', help: 'Extra damage of finishers against enemies that are off balance. 0.3 = 30 %.', min: 0, max: 1, decimal: true, step: 0.05, fallback: 0.3 },
      { path: ['feel', 'finisherBonusPlayers'], label: 'Finisher bonus against players', help: 'The same against players.', min: 0, max: 1, decimal: true, step: 0.05, fallback: 0.15 },
      { path: ['feel', 'airHolds'], label: 'Hits in the air', help: 'How many hits hold an enemy up after a launch before it falls.', min: 0, max: 20, fallback: 6 },
      { path: ['feel', 'airHoldsPlayers'], label: 'Hits in the air against players', help: 'The same for players.', min: 0, max: 20, fallback: 2 }
    ]
  }
];
const FEEL_SWITCHES: Array<{ key: string; label: string }> = [
  { key: 'hitStop', label: 'Strong hits hold both sides for a moment' },
  { key: 'slowMotion', label: 'The strongest hits slow the picture for a moment' },
  { key: 'confirmSounds', label: 'Attackers hear what their hit did' }
];
const FIELDS = SECTIONS.flatMap((section) => section.fields);

/**
 * Editor for plugins/Hecate/combat.yml: dodge, endurance, ultimates, combat flow, PVP damage and feel. Mirrors CombatConfig.validate.
 */
export function HecateCombatWorkspace({ selectedPath, yaml, disabled, onYamlChange }: { selectedPath: string; yaml: string; disabled: boolean; onYamlChange: (yaml: string) => void }) {
  const parsed = useMemo(() => parseYaml(yaml), [yaml]);
  const data = parsed.data;
  const hints = validate(data);

  // Edit through the YAML document so the comments in the file survive.
  const setIn = (path: Array<string | number>, value: unknown) => {
    const doc = parseDocument(yaml || '{}');
    doc.setIn(path, doc.createNode(value));
    onYamlChange(doc.toString());
  };
  const key = String(data.dodge?.key ?? 'STRAFE').toUpperCase();

  return (
    <ScrollArea h="calc(100dvh - var(--app-shell-header-height, 54px))">
      <Box p="lg">
        <Group justify="space-between" mb="md">
          <Box>
            <Title order={2}>{selectedPath || 'combat.yml'}</Title>
            <Text c="dimmed" size="sm">Dodge, endurance, ultimates, combat flow, PVP damage and feel</Text>
          </Box>
          <Group gap="xs">
            <Badge variant="outline">Hecate</Badge>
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
                <Alert variant="light" title="How it works">In combat mode, the dodge key rolls the player and opens a short evade window. During it, all entity damage and negative effects are ignored, so every skill can be dodged. Each dodge spends endurance. Ultimates wind up audibly first; a stun or fear during the windup cancels them without starting the cooldown.</Alert>
                <Paper p="md" withBorder className="slotBox">
                  <Stack gap="sm">
                    <Switch label="Dodge enabled" checked={data.dodge?.enabled !== false} disabled={disabled} onChange={(event) => setIn(['dodge', 'enabled'], event.currentTarget.checked)} />
                    <Text size="sm" fw={500}>Default dodge key</Text>
                    <Text size="xs" c="dimmed">The key, dodging backwards and the double-tap window are defaults. Players can choose their own with /settings.</Text>
                    <SegmentedControl value={key} disabled={disabled} data={[{ value: 'STRAFE', label: 'Double-tap A or D' }, { value: 'SNEAK', label: 'Double-tap sneak' }, { value: 'SPRINT', label: 'Double-tap sprint' }, { value: 'SNEAK_DIRECTION', label: 'Sneak + direction' }]}
                      onChange={(value) => setIn(['dodge', 'key'], value)} />
                    <Text size="xs" c="dimmed">{key === 'STRAFE' ? 'Double-tap left or right to dodge sideways, even while moving forward or backward. W never triggers a dodge.' : key === 'SNEAK_DIRECTION' ? 'Press sneak once together with W, A, S or D to dodge that way. Sneak alone does nothing. With W held, A or D dodges sideways.' : 'Use hold mode for the selected key. A or D dodges sideways even while holding W.'}</Text>
                    {key === 'STRAFE' && <Switch label="Double-tap S dodges backwards by default" checked={data.dodge?.back !== false} disabled={disabled} onChange={(event) => setIn(['dodge', 'back'], event.currentTarget.checked)} />}
                    <Switch label="Stun or fear interrupts an ultimate windup" checked={data.ultimate?.interruptOnHardCC !== false} disabled={disabled} onChange={(event) => setIn(['ultimate', 'interruptOnHardCC'], event.currentTarget.checked)} />
                    <Switch label="A dodge or dash skill readies the next weapon hit" checked={data.flow?.swingCancel !== false} disabled={disabled} onChange={(event) => setIn(['flow', 'swingCancel'], event.currentTarget.checked)} />
                    {FEEL_SWITCHES.map((item) => <Switch key={item.key} label={item.label} checked={data.feel?.[item.key] !== false} disabled={disabled} onChange={(event) => setIn(['feel', item.key], event.currentTarget.checked)} />)}
                  </Stack>
                </Paper>
                {SECTIONS.map((section) => (
                  <Paper key={section.title} p="md" withBorder className="slotBox">
                    <Stack gap="sm">
                      <Text fw={700}>{section.title}</Text>
                      <Text size="sm" c="dimmed">{section.help}</Text>
                      <SimpleGrid cols={{ base: 1, md: 3 }}>
                        {section.fields.map((field) => (
                          <NumberInput key={field.path.join('.')} label={field.label} description={field.help} value={Number(get(data, field.path) ?? field.fallback ?? 0)}
                            min={field.min} max={field.max} step={field.step ?? 1} decimalScale={field.decimal ? 2 : 0} allowDecimal={!!field.decimal} disabled={disabled}
                            onChange={(value) => {
                              const number = Number(value || 0);
                              setIn(field.path, field.decimal ? Math.round(number * 100) / 100 : Math.floor(number));
                            }} />
                        ))}
                      </SimpleGrid>
                    </Stack>
                  </Paper>
                ))}
              </Stack>
            </Tabs.Panel>
            <Tabs.Panel value="yaml" pt="md">
              <RawYamlEditor value={yaml} disabled={disabled} minRows={24} onChange={onYamlChange} />
            </Tabs.Panel>
          </Tabs>
        )}
      </Box>
    </ScrollArea>
  );
}

function validate(data: Data): string[] {
  const hints: string[] = [];
  for (const section of ['dodge', 'ultimate']) {
    if (!data[section] || typeof data[section] !== 'object') hints.push(`Missing section '${section}'.`);
  }
  const dodge = data.dodge || {};
  if (dodge.enabled !== undefined && typeof dodge.enabled !== 'boolean') hints.push('dodge.enabled must be true or false.');
  if (dodge.back !== undefined && typeof dodge.back !== 'boolean') hints.push('dodge.back must be true or false.');
  if (dodge.key === undefined) hints.push("Missing 'dodge.key'.");
  else if (!['STRAFE', 'SNEAK', 'SPRINT', 'SNEAK_DIRECTION'].includes(String(dodge.key).toUpperCase())) hints.push('dodge.key must be STRAFE, SNEAK, SPRINT or SNEAK_DIRECTION.');
  const interrupt = data.ultimate?.interruptOnHardCC;
  if (interrupt !== undefined && typeof interrupt !== 'boolean') hints.push('ultimate.interruptOnHardCC must be true or false.');
  if (data.flow !== undefined && (!data.flow || typeof data.flow !== 'object' || Array.isArray(data.flow))) hints.push("'flow' must be a section.");
  const swingCancel = data.flow?.swingCancel;
  if (swingCancel !== undefined && typeof swingCancel !== 'boolean') hints.push('flow.swingCancel must be true or false.');
  if (data.pvp !== undefined && (!data.pvp || typeof data.pvp !== 'object' || Array.isArray(data.pvp))) hints.push("'pvp' must be a section.");
  if (data.feel !== undefined && (!data.feel || typeof data.feel !== 'object' || Array.isArray(data.feel))) hints.push("'feel' must be a section.");
  for (const { key } of FEEL_SWITCHES) {
    if (data.feel?.[key] !== undefined && typeof data.feel[key] !== 'boolean') hints.push(`feel.${key} must be true or false.`);
  }
  for (const field of FIELDS) {
    const path = field.path.join('.');
    const raw = get(data, field.path);
    if (raw === undefined && field.fallback !== undefined) continue;
    if (raw === undefined) { hints.push(`Missing '${path}'.`); continue; }
    const value = Number(raw);
    if (typeof raw !== 'number' || !Number.isFinite(value) || (!field.decimal && !Number.isInteger(value))) { hints.push(`${path} must be ${field.decimal ? 'a number' : 'a whole number'}.`); continue; }
    if (value < field.min || value > field.max) hints.push(`${path} must be between ${field.min} and ${field.max}.`);
  }
  const cost = get(data, ['dodge', 'cost']);
  const max = get(data, ['dodge', 'endurance', 'max']);
  if (typeof cost === 'number' && typeof max === 'number' && cost > max) hints.push('dodge.cost must not be higher than dodge.endurance.max.');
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
