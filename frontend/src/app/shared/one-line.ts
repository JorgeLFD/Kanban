/**
 * Junta en una sola línea un texto con saltos de línea pegados: cada tramo de saltos, con los espacios que lo rodean,
 * pasa a ser un solo espacio. Los espacios del principio y del final se respetan (los quita la validación, si hace falta).
 *
 * Sin una expresión regular con `\s*` a los dos lados del salto: el texto se corta por los saltos y se recortan los
 * trozos, así el tiempo crece en línea con la longitud (SonarQube typescript:S8786).
 */
export function oneLine(text: string): string {
  const parts = text.split(/[\r\n]+/);
  const last = parts.length - 1;
  const kept: string[] = [];
  parts.forEach((part, i) => {
    let piece = part;
    if (i > 0) piece = piece.trimStart();
    if (i < last) piece = piece.trimEnd();
    // Una línea solo de espacios entre dos saltos desaparece; la primera y la última se conservan aunque queden vacías.
    if (piece !== '' || i === 0 || i === last) kept.push(piece);
  });
  return kept.join(' ');
}
