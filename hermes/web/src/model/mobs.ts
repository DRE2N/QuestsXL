const CODE = 'de.erethon.aether.creature.';
const STANDARD = ['AetherBaseMob', 'AetherPlayer', 'ModelledMob'].map((name) => CODE + name);

/** The Java class a mob needs for its looks. A class that was written for one mob stays. */
export function mobClass(mob: { class?: unknown; displayType?: unknown; modelId?: unknown }) {
  const current = String(mob.class ?? '').trim();
  if (current && !STANDARD.includes(current)) return current;
  return CODE + (mob.modelId ? 'ModelledMob' : String(mob.displayType).replace('minecraft:', '') === 'player' ? 'AetherPlayer' : 'AetherBaseMob');
}
