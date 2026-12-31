import { Component } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { vi } from 'vitest';
import { OVERLAY_SCROLL_HIDE_MS, OverlayScrollDirective } from './overlay-scroll';

@Component({
  imports: [OverlayScrollDirective],
  template: `<div id="y" appOverlayScroll="y"><p>contenido</p></div><div id="x" appOverlayScroll="x"></div>`
})
class HostComponent { }

/** Fija las medidas de un área desplazable: jsdom no calcula ninguna. */
function size(el: HTMLElement, m: { clientHeight?: number; scrollHeight?: number; clientWidth?: number; scrollWidth?: number }) {
  for (const [key, value] of Object.entries(m)) Object.defineProperty(el, key, { configurable: true, value });
}

/** Barra superpuesta (petición del PO, 31/12/2026): no ocupa sitio y solo se ve al desplazar. */
describe('OverlayScrollDirective', () => {
  let area: HTMLElement;
  let horizontal: HTMLElement;
  const thumb = (el: HTMLElement) => el.querySelector(':scope > .overlay-scroll-thumb') as HTMLElement;

  beforeEach(async () => {
    vi.useFakeTimers();
    await TestBed.configureTestingModule({ imports: [HostComponent] }).compileComponents();
    const fixture = TestBed.createComponent(HostComponent);
    fixture.detectChanges();
    area = fixture.nativeElement.querySelector('#y');
    horizontal = fixture.nativeElement.querySelector('#x');
    size(area, { clientHeight: 200, scrollHeight: 800, clientWidth: 288 });
    size(horizontal, { clientWidth: 400, scrollWidth: 1200, clientHeight: 300 });
  });

  afterEach(() => vi.useRealTimers());

  it('oculta la barra del navegador y añade una propia, decorativa, que empieza oculta', () => {
    expect(area.classList).toContain('overlay-scroll');
    expect(thumb(area).getAttribute('aria-hidden')).toBe('true');
    expect(thumb(area).classList).not.toContain('visible');
  });

  it('al desplazar aparece, proporcional y en el borde visible, y se oculta sola al parar', () => {
    area.scrollTop = 300;
    area.dispatchEvent(new Event('scroll'));
    const bar = thumb(area);
    expect(bar.classList).toContain('visible');
    // Recorrido 196 px (2 px de margen arriba y abajo); largo 196 · 200 / 800 = 49; a media altura, (196 - 49) · 300 / 600.
    expect(bar.style.height).toBe('49px');
    expect(bar.style.width).toBe('6px');
    expect(bar.style.transform).toBe('translate(280px, 376px)');
    vi.advanceTimersByTime(OVERLAY_SCROLL_HIDE_MS - 1);
    expect(bar.classList).toContain('visible');
    vi.advanceTimersByTime(1);
    expect(bar.classList).not.toContain('visible');
  });

  it('en horizontal va abajo y se mide a lo ancho', () => {
    horizontal.scrollLeft = 800;
    horizontal.dispatchEvent(new Event('scroll'));
    const bar = thumb(horizontal);
    expect(bar.classList).toContain('visible');
    // Recorrido 396 px; largo 396 · 400 / 1200 = 132; al final, 800 + 2 + 264.
    expect(bar.style.width).toBe('132px');
    expect(bar.style.transform).toBe('translate(1066px, 292px)');
  });

  it('si no hay nada que desplazar, no aparece', () => {
    size(area, { scrollHeight: 200 });
    area.dispatchEvent(new Event('scroll'));
    expect(thumb(area).classList).not.toContain('visible');
  });

  it('arrastrar la barra desplaza el área en proporción', () => {
    area.dispatchEvent(new Event('scroll'));
    const bar = thumb(area);
    bar.dispatchEvent(new PointerEvent('pointerdown', { clientY: 10, bubbles: true }));
    // 147 px de recorrido de la barra equivalen a 600 px de contenido.
    bar.dispatchEvent(new PointerEvent('pointermove', { clientY: 10 + 49, bubbles: true }));
    expect(area.scrollTop).toBe(200);
    expect(bar.classList).toContain('dragging');
    bar.dispatchEvent(new PointerEvent('pointerup', { bubbles: true }));
    expect(bar.classList).not.toContain('dragging');
  });
});
