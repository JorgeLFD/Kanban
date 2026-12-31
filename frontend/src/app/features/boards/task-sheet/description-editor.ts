import { Editor } from '@tiptap/core';
import Document from '@tiptap/extension-document';
import Paragraph from '@tiptap/extension-paragraph';
import Text from '@tiptap/extension-text';
import HardBreak from '@tiptap/extension-hard-break';
import Bold from '@tiptap/extension-bold';
import Italic from '@tiptap/extension-italic';
import Link from '@tiptap/extension-link';
import { BulletList, ListItem, ListKeymap, OrderedList } from '@tiptap/extension-list';
import { Placeholder, UndoRedo } from '@tiptap/extensions';
import { LINK_ATTRIBUTES, isAllowedLink } from '../../../shared/description-text';

/**
 * Editor de la descripción (diseño técnico del Hito 3, §8.2). Este archivo solo se descarga al empezar a editar una
 * descripción (la ficha lo carga con {@code import()}), así que Tiptap no pesa en el arranque ni al abrir la ficha.
 *
 * Solo lleva las extensiones permitidas: negrita, cursiva, listas, enlaces y saltos de línea. Lo que se pegue con otro
 * formato se queda en texto. El servidor lo vuelve a limpiar todo.
 */

/** Estado de la barra de botones: qué está activo donde está el cursor. */
export interface ToolbarState {
  bold: boolean;
  italic: boolean;
  bulletList: boolean;
  orderedList: boolean;
  link: boolean;
}

export interface DescriptionEditor {
  /** HTML actual. Un cuadro vacío da {@code <p></p>}. */
  html(): string;
  state(): ToolbarState;
  toggleBold(): void;
  toggleItalic(): void;
  toggleBulletList(): void;
  toggleOrderedList(): void;
  /** Dirección del enlace donde está el cursor, si lo hay. */
  currentLink(): string | null;
  /** Pone un enlace en lo seleccionado; sin selección, escribe la dirección como enlace. @return false si no se permite */
  setLink(url: string): boolean;
  unsetLink(): void;
  focus(): void;
  destroy(): void;
}

/**
 * @param element  donde se monta el cuadro de texto
 * @param html     descripción de partida (HTML limpio del servidor), o null
 * @param onChange se llama con cada cambio: {@code true} si cambió el texto, {@code false} si solo se movió el cursor
 */
export function createDescriptionEditor(element: HTMLElement, html: string | null,
                                        onChange: (textChanged: boolean) => void): DescriptionEditor {
  const editor = new Editor({
    element,
    content: html ?? '',
    extensions: [
      Document, Paragraph, Text, HardBreak, Bold, Italic,
      BulletList, OrderedList, ListItem, ListKeymap,
      Link.configure({
        openOnClick: false,
        autolink: true,
        linkOnPaste: true,
        defaultProtocol: 'https',
        isAllowedUri: url => isAllowedLink(url),
        HTMLAttributes: { ...LINK_ATTRIBUTES }
      }),
      UndoRedo,
      Placeholder.configure({ placeholder: 'Escribe la descripción…' })
    ],
    editorProps: {
      attributes: {
        class: 'description-editor-content',
        role: 'textbox',
        'aria-multiline': 'true',
        'aria-label': 'Descripción'
      }
    },
    onUpdate: () => onChange(true),
    onSelectionUpdate: () => onChange(false)
  });

  return {
    html: () => editor.getHTML(),
    state: () => ({
      bold: editor.isActive('bold'),
      italic: editor.isActive('italic'),
      bulletList: editor.isActive('bulletList'),
      orderedList: editor.isActive('orderedList'),
      link: editor.isActive('link')
    }),
    toggleBold: () => { editor.chain().focus().toggleBold().run(); },
    toggleItalic: () => { editor.chain().focus().toggleItalic().run(); },
    toggleBulletList: () => { editor.chain().focus().toggleBulletList().run(); },
    toggleOrderedList: () => { editor.chain().focus().toggleOrderedList().run(); },
    currentLink: () => (editor.getAttributes('link')['href'] as string | undefined) ?? null,
    setLink: url => {
      const href = url.trim();
      if (!isAllowedLink(href)) return false;
      if (editor.state.selection.empty && !editor.isActive('link')) {
        editor.chain().focus().insertContent({ type: 'text', text: href, marks: [{ type: 'link', attrs: { href } }] }).run();
      } else {
        editor.chain().focus().extendMarkRange('link').setLink({ href }).run();
      }
      return true;
    },
    unsetLink: () => { editor.chain().focus().extendMarkRange('link').unsetLink().run(); },
    focus: () => { editor.commands.focus('end'); },
    destroy: () => editor.destroy()
  };
}
