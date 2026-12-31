/**
 * Iniciales de un nombre para su círculo (Hito 3: autor de un comentario y, en la 3-3, responsables): la primera letra
 * de las dos primeras palabras, en mayúsculas («Jorge Luis Fernández» → «JL»; «ana» → «A»). «?» si no hay nombre.
 */
export function initials(name: string | null | undefined): string {
  const words = (name ?? '').trim().split(/\s+/).filter(Boolean);
  if (words.length === 0) return '?';
  return words.slice(0, 2).map(w => Array.from(w)[0].toLocaleUpperCase('es')).join('');
}
