import { DestroyRef, Directive, ElementRef, Renderer2, inject, input } from '@angular/core';

/** Tiempo que la barra sigue a la vista después del último desplazamiento. */
export const OVERLAY_SCROLL_HIDE_MS = 900;
/** Separación de la barra respecto a los bordes del área, en píxeles. */
const INSET = 2;
/** Grosor de la barra y largo mínimo, en píxeles. */
const THICKNESS = 6;
const MIN_LENGTH = 24;
/** Franja junto al borde donde, al pasar el ratón, aparece la barra para poder arrastrarla. */
const HOVER_STRIP = 14;

/**
 * Barra de desplazamiento superpuesta (petición del PO, 31/12/2026). La barra del navegador se oculta y no ocupa
 * sitio (clase `overlay-scroll`, en `_overlay-scroll.scss`). En su lugar, una barra fina se dibuja encima del contenido
 * solo mientras se desplaza, o con el ratón en la franja del borde, y se puede arrastrar. Desplazar con la rueda, el
 * panel táctil, el dedo o el arrastre de una tarjeta sigue igual.
 *
 * La barra va dentro del propio elemento desplazable (que pasa a `position: relative`) y se recoloca con cada
 * desplazamiento, así que se queda en el borde visible.
 */
@Directive({
  selector: '[appOverlayScroll]',
  host: { class: 'overlay-scroll' }
})
export class OverlayScrollDirective {
  /** Sentido del desplazamiento: `x`, horizontal (barra abajo); `y`, vertical (barra a la derecha). */
  readonly axis = input<'x' | 'y'>('y', { alias: 'appOverlayScroll' });

  private readonly host = inject<ElementRef<HTMLElement>>(ElementRef).nativeElement;
  private readonly renderer = inject(Renderer2);
  private readonly thumb: HTMLElement = this.renderer.createElement('div');
  private hideTimer: ReturnType<typeof setTimeout> | null = null;
  private dragging = false;
  private hovering = false;

  constructor() {
    this.renderer.addClass(this.thumb, 'overlay-scroll-thumb');
    this.renderer.setAttribute(this.thumb, 'aria-hidden', 'true');
    this.renderer.appendChild(this.host, this.thumb);
    const stop = [
      this.renderer.listen(this.host, 'scroll', () => this.show()),
      this.renderer.listen(this.host, 'pointermove', (e: PointerEvent) => this.hover(e)),
      this.renderer.listen(this.host, 'pointerleave', () => this.leave()),
      this.renderer.listen(this.thumb, 'pointerdown', (e: PointerEvent) => this.startDrag(e))
    ];
    inject(DestroyRef).onDestroy(() => {
      stop.forEach(fn => fn());
      if (this.hideTimer) clearTimeout(this.hideTimer);
    });
  }

  private get vertical(): boolean {
    return this.axis() === 'y';
  }

  /**
   * Medidas del área en el sentido de la barra. `cross` es dónde va la barra: el borde derecho, o el de abajo; si el
   * área es más alta que la ventana (un tablero con swimlanes), el borde de abajo de la parte que se ve.
   */
  private metrics() {
    const h = this.host;
    if (this.vertical) return { client: h.clientHeight, size: h.scrollHeight, pos: h.scrollTop, cross: h.clientWidth };
    const rect = h.getBoundingClientRect();
    const visible = rect.height > 0 ? Math.min(h.clientHeight, window.innerHeight - rect.top) : h.clientHeight;
    return { client: h.clientWidth, size: h.scrollWidth, pos: h.scrollLeft, cross: Math.max(THICKNESS + INSET, visible) };
  }

  /** Coloca la barra según el desplazamiento actual. Devuelve false si no hay nada que desplazar. */
  private place(): boolean {
    const { client, size, pos, cross } = this.metrics();
    const max = size - client;
    if (max <= 0) return false;
    const track = client - 2 * INSET;
    const length = Math.max(MIN_LENGTH, Math.round(track * client / size));
    const offset = Math.round((track - length) * pos / max);
    const along = (this.vertical ? this.host.scrollTop : this.host.scrollLeft) + INSET + offset;
    const across = (this.vertical ? this.host.scrollLeft : this.host.scrollTop) + cross - THICKNESS - INSET;
    const [x, y] = this.vertical ? [across, along] : [along, across];
    this.renderer.setStyle(this.thumb, this.vertical ? 'height' : 'width', `${length}px`);
    this.renderer.setStyle(this.thumb, this.vertical ? 'width' : 'height', `${THICKNESS}px`);
    this.renderer.setStyle(this.thumb, 'transform', `translate(${x}px, ${y}px)`);
    return true;
  }

  private show(): void {
    if (!this.place()) {
      this.renderer.removeClass(this.thumb, 'visible');
      return;
    }
    this.renderer.addClass(this.thumb, 'visible');
    this.scheduleHide();
  }

  private scheduleHide(): void {
    if (this.hideTimer) clearTimeout(this.hideTimer);
    this.hideTimer = setTimeout(() => {
      this.hideTimer = null;
      if (!this.dragging && !this.hovering) this.renderer.removeClass(this.thumb, 'visible');
    }, OVERLAY_SCROLL_HIDE_MS);
  }

  /** Con el ratón en la franja del borde, la barra aparece para poder arrastrarla. */
  private hover(event: PointerEvent): void {
    if (event.pointerType !== 'mouse' || this.dragging) return;
    const rect = this.host.getBoundingClientRect();
    const edge = this.vertical ? rect.right - event.clientX : rect.top + this.metrics().cross - event.clientY;
    const near = edge >= 0 && edge <= HOVER_STRIP;
    if (near === this.hovering) return;
    this.hovering = near;
    if (near) {
      if (this.place()) this.renderer.addClass(this.thumb, 'visible');
    } else {
      this.scheduleHide();
    }
  }

  private leave(): void {
    this.hovering = false;
    if (!this.dragging) this.scheduleHide();
  }

  /** Arrastrar la barra desplaza el área en proporción, como la barra del navegador. */
  private startDrag(event: PointerEvent): void {
    const { client, size } = this.metrics();
    const max = size - client;
    if (max <= 0) return;
    event.preventDefault();
    event.stopPropagation();
    const track = client - 2 * INSET;
    const length = Math.max(MIN_LENGTH, Math.round(track * client / size));
    const ratio = max / Math.max(1, track - length);
    const start = this.vertical ? event.clientY : event.clientX;
    const startScroll = this.vertical ? this.host.scrollTop : this.host.scrollLeft;
    this.dragging = true;
    this.renderer.addClass(this.thumb, 'dragging');
    this.thumb.setPointerCapture?.(event.pointerId);
    const move = this.renderer.listen(this.thumb, 'pointermove', (e: PointerEvent) => {
      const value = startScroll + ((this.vertical ? e.clientY : e.clientX) - start) * ratio;
      if (this.vertical) this.host.scrollTop = value;
      else this.host.scrollLeft = value;
      this.show();
    });
    const end = () => {
      move();
      up();
      cancel();
      this.dragging = false;
      this.renderer.removeClass(this.thumb, 'dragging');
      this.scheduleHide();
    };
    const up = this.renderer.listen(this.thumb, 'pointerup', end);
    const cancel = this.renderer.listen(this.thumb, 'pointercancel', end);
  }
}
