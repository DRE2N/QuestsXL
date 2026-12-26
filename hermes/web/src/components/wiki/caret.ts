const COPIED = ['boxSizing', 'width', 'paddingTop', 'paddingRight', 'paddingBottom', 'paddingLeft', 'borderTopWidth', 'borderRightWidth', 'borderBottomWidth', 'borderLeftWidth', 'fontFamily', 'fontSize', 'fontWeight', 'lineHeight', 'letterSpacing', 'tabSize'] as const;

/** Where a character of a text field is, relative to the field. A hidden copy of the text is measured for it. */
export function caretPosition(field: HTMLTextAreaElement, index: number) {
  const style = getComputedStyle(field);
  const copy = document.createElement('div');
  for (const property of COPIED) copy.style[property] = style[property];
  Object.assign(copy.style, { position: 'absolute', visibility: 'hidden', whiteSpace: 'pre-wrap', overflowWrap: 'break-word', borderStyle: 'solid' });
  // The scroll bar takes room away from the text.
  copy.style.width = `${field.clientWidth}px`;
  copy.textContent = field.value.slice(0, index);
  const marker = document.createElement('span');
  marker.textContent = '​';
  copy.append(marker);
  document.body.append(copy);
  const position = { left: marker.offsetLeft, top: marker.offsetTop - field.scrollTop, line: marker.offsetHeight };
  copy.remove();
  return position;
}

/** Changes a text field like typing does, so that Ctrl+Z of the browser takes it back. */
export function typeInto(field: HTMLTextAreaElement, start: number, end: number, text: string) {
  field.focus();
  field.setSelectionRange(start, end);
  if (document.execCommand(text ? 'insertText' : 'delete', false, text)) return;
  field.setRangeText(text, start, end, 'end');
  field.dispatchEvent(new Event('input', { bubbles: true }));
}
