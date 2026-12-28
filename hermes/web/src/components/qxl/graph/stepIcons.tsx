import {
  IconArrowBigRightLines, IconBolt, IconBox, IconChecklist, IconClock, IconCoin, IconCube, IconFilter, IconFish, IconFlag, IconGhost, IconGift, IconHandClick, IconHourglass, IconMapPin,
  IconMessage, IconMessageCircle, IconPlayerStop, IconRepeat, IconRun, IconScoreboard, IconShield, IconSkull, IconStar, IconSwords, IconTarget, IconTrash, IconUserOff, IconUsers, IconVolume, type Icon
} from '@tabler/icons-react';
import type { EntryCategory } from '../../../api/types';

const ICONS: Record<string, Icon> = {
  message: IconMessage, title: IconMessage, objective_display: IconMessage, talk: IconMessageCircle, play_dialogue: IconMessageCircle,
  spawn_mob: IconGhost, spawner: IconGhost, remove_mob: IconUserOff, hide_mob: IconUserOff, show_mob: IconGhost, walk_mob: IconRun,
  give_item: IconGift, give_starter_weapon: IconGift, remove_item: IconTrash, give_currency: IconCoin, remove_currency: IconCoin,
  event_participation: IconStar, score: IconScoreboard, repeat: IconRepeat, delay: IconClock, run_as: IconUsers,
  stop_event: IconPlayerStop, stage: IconArrowBigRightLines, play_sound: IconVolume, teleport: IconMapPin, track_location: IconMapPin, start_quest: IconFlag, start_event: IconFlag,
  set_block: IconCube, place_scenery: IconCube, set_instance_block: IconCube, kill_mob: IconSwords, kill_player: IconSkull, interact_mob: IconMessageCircle, block_interact: IconHandClick, use_prop: IconHandClick, escort_mob: IconRun, entity_interact: IconHandClick,
  location: IconMapPin, enter_region: IconMapPin, wait: IconHourglass, timer: IconClock, timed_defense: IconShield, break_block: IconCube, place_item: IconCube,
  deliver_item: IconBox, catch_fish: IconFish, pickup_item: IconBox, drop_item: IconBox, job_craft_item: IconBox, complete_event: IconChecklist, complete_quest: IconChecklist
};

export function StepIcon({ category, type }: { category: EntryCategory; type: string }) {
  const Glyph = category === 'condition' ? IconFilter : ICONS[type] ?? (category === 'objective' ? IconTarget : IconBolt);
  return <Glyph size={16} stroke={1.8} aria-hidden />;
}
