import { isMap, parseDocument } from 'yaml';
import { readTranslation, writeTranslation } from '../lib/translations';

/** A file name that people can read and every plugin accepts. */
export function idFromName(name: string) {
  return name.trim().replace(/ä/g, 'ae').replace(/ö/g, 'oe').replace(/ü/g, 'ue').replace(/Ä/g, 'Ae').replace(/Ö/g, 'Oe').replace(/Ü/g, 'Ue').replace(/ß/g, 'ss')
    .replace(/['’]/g, '').replace(/[^A-Za-z0-9_-]+/g, '_').replace(/^_+|_+$/g, '');
}

export function freeId(wanted: string, taken: Iterable<string>) {
  const known = new Set([...taken].map((id) => id.toLowerCase()));
  if (!known.has(wanted.toLowerCase())) return wanted;
  let number = 2;
  while (known.has(`${wanted}_${number}`.toLowerCase())) number++;
  return `${wanted}_${number}`;
}

/** Puts the new ID wherever the file refers to itself. */
export function replaceOwnId(yaml: string, oldId: string, newId: string) {
  const id = oldId.replace(/[.*+?^${}()|[\]\\]/g, '\\$&');
  return yaml.replace(new RegExp(`((?:^|[\\s{,;-])["']?(?:key|id|event|quest)["']?\\s*[:=]\\s*["']?(?:erethon:)?)${id}(?=["']?\\s*(?:$|[;,}\\]#]))`, 'gm'), `$1${newId}`);
}

const NAME_FIELDS = ['displayName', 'name', 'sender'];

/** Writes the name for players into the field that the file already has for it. */
export function setName(yaml: string, name: string, german = name): string {
  const doc = parseDocument(yaml);
  if (doc.errors.length > 0 || !isMap(doc.contents)) return yaml;
  const jobName = doc.getIn(['translations', 'name.en']);
  if (jobName !== undefined) {
    doc.setIn(['translations', 'name.en'], name);
    doc.setIn(['translations', 'name.de'], german);
    return doc.toString({ lineWidth: 0 });
  }
  const field = NAME_FIELDS.find((candidate) => doc.has(candidate));
  if (!field) return yaml;
  const value = doc.get(field);
  if (isMap(value)) {
    for (const [language, text] of [['en', name], ['en_us', name], ['de', german], ['de_de', german]]) if (value.has(language)) value.set(language, text);
  } else {
    const old = readTranslation(value);
    // Only quests and events save both languages in one text.
    doc.set(field, old.any !== undefined && field === 'name' ? name : writeTranslation({ en: name, de: german }));
  }
  return doc.toString({ lineWidth: 0 });
}
