/** Largo máximo de la descripción, en caracteres de texto (Hito 3 §4). */
export const MAX_DESCRIPTION_LENGTH = 10_000;

/**
 * Caracteres de texto de una descripción en HTML, contados igual que el servidor (TaskDescriptionSanitizer): el texto
 * de cada nodo, en unidades de JavaScript (un emoji cuenta 2, como en Java), y 1 por cada salto de línea; las etiquetas
 * no cuentan.
 */
export function descriptionTextLength(html: string | null | undefined): number {
  if (!html) return 0;
  const root = new DOMParser().parseFromString(`<body>${html}</body>`, 'text/html').body;
  let total = 0;
  const walker = root.ownerDocument.createTreeWalker(root, NodeFilter.SHOW_TEXT | NodeFilter.SHOW_ELEMENT);
  for (let node = walker.nextNode(); node; node = walker.nextNode()) {
    if (node.nodeType === Node.TEXT_NODE) total += (node as Text).data.length;
    else if ((node as Element).tagName === 'BR') total++;
  }
  return total;
}

/** La descripción no tiene ningún texto (solo espacios o párrafos vacíos): se guarda como «sin descripción». */
export function isBlankDescription(html: string | null | undefined): boolean {
  if (!html) return true;
  return (new DOMParser().parseFromString(`<body>${html}</body>`, 'text/html').body.textContent ?? '').trim() === '';
}

/** Protocolos de enlace permitidos, los mismos que en el servidor. */
const ALLOWED_LINK = /^(https?:\/\/[^\s/?#]+|mailto:[^\s]+)/i;

/** Dirección que se puede poner en un enlace de la descripción: {@code http://}, {@code https://} o {@code mailto:}. */
export function isAllowedLink(url: string | null | undefined): boolean {
  const value = (url ?? '').trim();
  if (!ALLOWED_LINK.test(value)) return false;
  try {
    const parsed = new URL(value);
    return ['http:', 'https:', 'mailto:'].includes(parsed.protocol);
  } catch {
    return false;
  }
}

/** Atributos de todo enlace de la descripción; el servidor los vuelve a poner. */
export const LINK_ATTRIBUTES = { target: '_blank', rel: 'noopener noreferrer nofollow' } as const;
