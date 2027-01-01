import { isMap, isScalar, isSeq, parseDocument, type Document, type Node } from 'yaml';

function equal(left: unknown, right: unknown) {
  return JSON.stringify(left) === JSON.stringify(right);
}

function object(value: unknown): value is Record<string, unknown> {
  return value != null && typeof value === 'object' && !Array.isArray(value);
}

function identity(value: unknown) {
  if (!object(value)) return undefined;
  return value.key ?? value.id;
}

/** Applies the visual model's changes to the existing YAML nodes, keeping untouched syntax and comments. */
export function patchYaml(source: string, beforeYaml: string, afterYaml: string) {
  if (!source.trim()) return afterYaml;
  const doc = parseDocument(source);
  if (doc.errors.length) return source;
  const before = parseDocument(beforeYaml).toJS();
  const after = parseDocument(afterYaml).toJS();
  const patch = (node: Node | null | undefined, previous: unknown, next: unknown): Node | null => {
    if (equal(previous, next) && node != null) return node;
    if (isMap(node) && object(previous) && object(next)) {
      for (const name of Object.keys(previous)) if (!Object.hasOwn(next, name)) node.delete(name);
      for (const [name, value] of Object.entries(next)) {
        if (equal(previous[name], value) && Object.hasOwn(previous, name)) continue;
        const current = node.get(name, true) as Node | undefined;
        node.set(name, patch(current, previous[name], value));
      }
      return node;
    }
    if (isSeq(node) && Array.isArray(previous) && Array.isArray(next)) {
      const items = [...node.items] as (Node | null)[];
      const keyed = previous.every((item) => identity(item) !== undefined) && next.every((item) => identity(item) !== undefined);
      node.items = next.map((value, index) => {
        let oldIndex = keyed ? previous.findIndex((item) => identity(item) === identity(value)) : index;
        if (oldIndex < 0 && previous.length === next.length
            && !next.some((item) => identity(item) === identity(previous[index]))) oldIndex = index;
        return patch(items[oldIndex], previous[oldIndex], value);
      });
      return node;
    }
    if (isScalar(node) && (next == null || typeof next !== 'object')) {
      node.value = next;
      return node;
    }
    const replacement = doc.createNode(next) as Node;
    if (node) {
      replacement.comment = node.comment;
      replacement.commentBefore = node.commentBefore;
      replacement.spaceBefore = node.spaceBefore;
    }
    return replacement;
  };

  doc.contents = patch(doc.contents as Node, before, after) as typeof doc.contents;
  return writeYaml(doc, source);
}

/** Writes a changed document in the style of its source. */
export function writeYaml(doc: Document.Parsed, source: string) {
  return doc.toString({ lineWidth: 0, flowCollectionPadding: !/[[{][^\s\]}{]/.test(source.replace(/\{\{.*?}}/g, '')) });
}
