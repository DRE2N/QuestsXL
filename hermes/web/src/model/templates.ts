import { BUILDINGS } from './templates/buildings';
import { EVENTS } from './templates/events';
import { INTERACTIONS } from './templates/interactions';
import { ITEMS } from './templates/items';
import { MOBS } from './templates/mobs';
import { QUESTS } from './templates/quests';
import type { Template } from './templates/shared';

export type { Answers, Places, Question, Template, TemplatePlace } from './templates/shared';

/** What new content can start with, by type. */
export const TEMPLATES: Record<string, Template[]> = { events: EVENTS, quests: QUESTS, interactions: INTERACTIONS, hephaestusItems: ITEMS, aetherMobs: MOBS, factionsBuildings: BUILDINGS };
