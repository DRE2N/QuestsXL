import { stringify } from 'yaml';
import type { Point } from '../places';

export type Answers = Record<string, string | number>;
export type Question = {
  id: string; label: string; kind: 'mob' | 'item' | 'number' | 'dialogue' | 'quest' | 'upgrade' | 'stat' | 'block' | 'text' | 'choice'
    | 'entity' | 'spell' | 'shop' | 'building' | 'resource' | 'population';
  value?: string | number; optional?: boolean;
  /** The lowest number, usually 1. */
  min?: number;
  /** The answers of a choice. */
  options?: Array<{ value: string; label: string }>;
};
/** @property block whether it is one block, which can be clicked in the game */
export type TemplatePlace = { id: string; label: string; block?: boolean };
export type Places = Record<string, Point | undefined>;
export type Template = {
  id: string; label: string; description: string;
  /** The heading it is listed under. Without one it comes first. */
  group?: string;
  questions: Question[];
  /** Where the content happens. All of them can also be chosen later. */
  places?: TemplatePlace[];
  /** What is left to do after the file was created. */
  next?: string;
  build: (id: string, name: string, answers: Answers, places: Places) => string;
};

export const ADVANCED = 'More advanced';
export const HERE: TemplatePlace = { id: 'place', label: 'Place' };

export const yaml = (content: unknown) => stringify(content, { lineWidth: 0, aliasDuplicateObjects: false });
export const both = (en: string, de: string) => `en=${en}; de=${de}`;
export const message = (en: string, de: string, key = 'message') => ({ key, type: 'message', message: both(en, de) });
export const sound = (id: string, key = 'sound') => ({ key, type: 'play_sound', sound: id });
export const money = (amount: number) => ({ key: 'money', type: 'give_currency', currency: 'herone', amount });
export const experience = (size: string) => ({ key: 'experience', type: 'give_experience', size });
export const wait = (seconds: number, actions: object[], key = 'later') => ({ key, type: 'delay', duration: seconds, actions });
export const stage = (number: number) => ({ key: 'continue', type: 'stage', stage: number });

/** A place that was chosen, or a point that the map shows as not set yet. */
export function at(place: Point | undefined, up = 0) {
  return place ? { world: place.world, x: Math.floor(place.x), y: Math.floor(place.y) + up, z: Math.floor(place.z) } : { world: 'Erethon', x: 0, y: 64 + up, z: 0 };
}
