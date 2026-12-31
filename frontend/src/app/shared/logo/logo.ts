import { Component, input } from '@angular/core';

/**
 * Logotipo de Kanbanana: una banana con tres destellos (rediseño visual §2). Es decorativo: quien lo usa pone al lado
 * el nombre «Kanbanana» o una etiqueta. El contorno es marrón muy oscuro en todas partes, también sobre azul marino.
 * Los destellos se pueden quitar en tamaños pequeños con `sparkles`.
 */
@Component({
  selector: 'app-logo',
  template: `
    <svg class="logo" [attr.width]="size()" [attr.height]="size()" viewBox="0 0 48 48" aria-hidden="true" focusable="false">
      @if (sparkles()) {
        <g class="sparkles"><path d="M10 11l3 3.6" /><path d="M17.5 5.5l.6 4.6" /><path d="M4.5 18l4.6 1" /></g>
      }
      <path class="stem" d="M35.6 13 34.9 6.6c-.1-1 .6-1.8 1.6-1.8h1.8c.9 0 1.6.6 1.7 1.5l1.2 6.9z" />
      <path class="peel" d="M5 25.5C8.5 37 19.5 43 30 40.6c9.4-2.2 14.6-12.4 11.9-27.8L35.4 12.4c1.6 9.8-2.6 17.2-10.6 18.8-7.4 1.5-14.2-.8-19.8-5.7z" />
      <path class="shine" d="M10.5 32.5c5.6 5 14.6 6.6 21.8 3.4" />
    </svg>
  `,
  styles: `
    :host { display: inline-flex; }
    .logo { display: block; overflow: visible; }
    .sparkles { fill: none; stroke: var(--color-brand); stroke-width: 3.2; stroke-linecap: round; }
    .stem { fill: #8a5a2b; stroke: var(--color-logo-outline); stroke-width: 2.4; stroke-linejoin: round; }
    .peel { fill: var(--color-brand); stroke: var(--color-logo-outline); stroke-width: 2.6; stroke-linejoin: round; }
    .shine { fill: none; stroke: #ffe48a; stroke-width: 2.6; stroke-linecap: round; }
  `
})
export class LogoComponent {
  /** Lado en píxeles. */
  readonly size = input(24);
  /** Destellos alrededor de la banana. */
  readonly sparkles = input(true);
}
