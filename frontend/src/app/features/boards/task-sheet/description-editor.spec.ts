import { createDescriptionEditor } from './description-editor';
import { descriptionTextLength, isAllowedLink, isBlankDescription } from '../../../shared/description-text';
import { TASK_COLORS, taskColorLabel, taskColorValue } from '../../../shared/task-colors';

/**
 * Editor de la descripción con Tiptap de verdad (diseño técnico del Hito 3, §8.2 y plan de pruebas de 3-1): los
 * botones producen el HTML esperado, solo existe el formato permitido y los enlaces no permitidos se rechazan.
 */
describe('editor de la descripción (Tiptap)', () => {
  let host: HTMLElement;

  beforeEach(() => {
    host = document.createElement('div');
    document.body.appendChild(host);
  });

  afterEach(() => host.remove());

  function select(editorHost: HTMLElement, text: string): void {
    // Selecciona el texto dentro del cuadro con la API de selección del DOM, como haría el usuario.
    const content = editorHost.querySelector('.ProseMirror') as HTMLElement;
    // ProseMirror solo lee la selección del DOM con el foco en el cuadro (jsdom solo enfoca con tabindex).
    content.tabIndex = 0;
    content.focus();
    const walker = document.createTreeWalker(content, NodeFilter.SHOW_TEXT);
    for (let node = walker.nextNode(); node; node = walker.nextNode()) {
      const start = (node as Text).data.indexOf(text);
      if (start < 0) continue;
      const range = document.createRange();
      range.setStart(node, start);
      range.setEnd(node, start + text.length);
      const selection = window.getSelection()!;
      selection.removeAllRanges();
      selection.addRange(range);
      document.dispatchEvent(new Event('selectionchange'));
      return;
    }
    throw new Error('Texto no encontrado: ' + text);
  }

  it('arranca con la descripción y la devuelve igual', () => {
    const html = '<p><strong>Hola</strong> <em>mundo</em><br>línea</p><ul><li><p>uno</p></li></ul><ol><li><p>dos</p></li></ol>';
    const editor = createDescriptionEditor(host, html, () => undefined);
    expect(editor.html()).toBe(html);
    editor.destroy();
  });

  it('un cuadro vacío da un párrafo vacío, que cuenta como «sin descripción»', () => {
    const editor = createDescriptionEditor(host, null, () => undefined);
    expect(editor.html()).toBe('<p></p>');
    expect(isBlankDescription(editor.html())).toBe(true);
    editor.destroy();
  });

  it('no conserva nada fuera del formato permitido', () => {
    const editor = createDescriptionEditor(host,
      '<h1>Título</h1><p style="color:red"><span style="font-size:40px">grande</span><u>sub</u><img src="x.png"></p>'
      + '<table><tr><td>celda</td></tr></table><script>alert(1)</script>', () => undefined);
    const html = editor.html();
    for (const forbidden of ['<h1', 'style=', '<span', '<u>', '<img', '<table', '<script']) expect(html).not.toContain(forbidden);
    expect(html).toContain('Título');
    expect(html).toContain('grande');
    expect(html).toContain('celda');
    editor.destroy();
  });

  it('los botones de negrita, cursiva y listas producen su HTML y marcan su estado', () => {
    const changes: boolean[] = [];
    const editor = createDescriptionEditor(host, '<p>uno dos</p>', (changed: boolean) => { changes.push(changed); });
    select(host, 'dos');
    editor.toggleBold();
    expect(editor.html()).toBe('<p>uno <strong>dos</strong></p>');
    expect(editor.state().bold).toBe(true);
    editor.toggleItalic();
    expect(editor.html()).toBe('<p>uno <strong><em>dos</em></strong></p>');
    expect(changes).toContain(true);

    editor.toggleBulletList();
    expect(editor.html()).toBe('<ul><li><p>uno <strong><em>dos</em></strong></p></li></ul>');
    expect(editor.state().bulletList).toBe(true);
    editor.toggleOrderedList();
    expect(editor.html()).toBe('<ol><li><p>uno <strong><em>dos</em></strong></p></li></ol>');
    expect(editor.state()).toEqual(expect.objectContaining({ orderedList: true, bulletList: false }));
    editor.destroy();
  });

  it('los enlaces llevan target y rel; los no permitidos se rechazan y se quitan con «Quitar enlace»', () => {
    const editor = createDescriptionEditor(host, '<p>ver web</p>', () => undefined);
    select(host, 'web');
    expect(editor.setLink('javascript:alert(1)')).toBe(false);
    expect(editor.setLink('data:text/html,hola')).toBe(false);
    expect(editor.setLink('/relativo')).toBe(false);
    expect(editor.html()).toBe('<p>ver web</p>');

    expect(editor.setLink('https://example.com')).toBe(true);
    expect(editor.html()).toBe(
      '<p>ver <a target="_blank" rel="noopener noreferrer nofollow" href="https://example.com">web</a></p>');
    expect(editor.state().link).toBe(true);
    expect(editor.currentLink()).toBe('https://example.com');
    editor.unsetLink();
    expect(editor.html()).toBe('<p>ver web</p>');
    editor.destroy();
  });

  it('un enlace no permitido que llegue en el contenido no se conserva como enlace', () => {
    const editor = createDescriptionEditor(host, '<p><a href="javascript:alert(1)">mal</a></p>', () => undefined);
    expect(editor.html()).not.toContain('javascript:');
    expect(editor.html()).toContain('mal');
    editor.destroy();
  });

  it('el cuadro tiene su nombre para los lectores de pantalla', () => {
    const editor = createDescriptionEditor(host, null, () => undefined);
    const box = host.querySelector('.ProseMirror')!;
    expect(box.getAttribute('role')).toBe('textbox');
    expect(box.getAttribute('aria-label')).toBe('Descripción');
    expect(box.getAttribute('aria-multiline')).toBe('true');
    editor.destroy();
    expect(host.querySelector('.ProseMirror')).toBeNull();
  });
});

describe('descriptionTextLength: cuenta igual que el servidor', () => {
  it('solo el texto, sin etiquetas, y 1 por salto de línea', () => {
    expect(descriptionTextLength(null)).toBe(0);
    expect(descriptionTextLength('<p><strong>ab</strong>c</p>')).toBe(3);
    expect(descriptionTextLength('<ul><li><p>a</p></li><li><p>b</p></li></ul>')).toBe(2);
    expect(descriptionTextLength('<p>a<br>b</p>')).toBe(3);
    expect(descriptionTextLength('<p>&lt;&amp;</p>')).toBe(2);
  });

  it('10 000 justos y un emoji cuenta 2, como en Java', () => {
    expect(descriptionTextLength('<p>' + 'a'.repeat(5_000) + '</p><ul><li>' + 'b'.repeat(4_999) + '<br></li></ul>')).toBe(10_000);
    expect(descriptionTextLength('<p>' + '😀'.repeat(5_000) + '</p>')).toBe(10_000);
  });
});

describe('isAllowedLink', () => {
  it('solo http, https y mailto', () => {
    for (const ok of ['https://example.com', 'http://example.com/a?b=1', 'mailto:ana@example.com', 'HTTPS://EXAMPLE.COM']) {
      expect(isAllowedLink(ok)).toBe(true);
    }
    for (const bad of ['javascript:alert(1)', ' javascript:alert(1)', 'JAVASCRIPT:alert(1)', 'data:text/html,x', '/relativo',
      'example.com', '//example.com', 'ftp://example.com', 'https://', '', null]) {
      expect(isAllowedLink(bad)).toBe(false);
    }
  });
});

describe('colores de la tarea', () => {
  it('sin color y los 8 colores, cada uno con su nombre y su variable; sin color, el gris claro', () => {
    expect(TASK_COLORS.map(c => c.label)).toEqual(
      ['Sin color', 'Rojo', 'Naranja', 'Amarillo', 'Verde', 'Turquesa', 'Azul', 'Morado', 'Rosa']);
    expect(taskColorValue(null)).toBe('var(--task-color-none)');
    expect(taskColorValue('YELLOW')).toBe('var(--task-color-yellow)');
    expect(taskColorLabel('TEAL')).toBe('Turquesa');
    expect(taskColorLabel(null)).toBe('Sin color');
  });
});
