package com.kanban.boards.service;

import com.kanban.shared.exception.ErrorCode;
import com.kanban.shared.exception.KanbanException;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.nodes.Node;
import org.jsoup.nodes.TextNode;
import org.jsoup.safety.Cleaner;
import org.jsoup.safety.Safelist;
import org.jsoup.select.NodeTraversor;
import org.springframework.stereotype.Component;

/**
 * Limpia la descripción de una tarea (diseño técnico del Hito 3, §8.1). Solo deja negrita, cursiva, párrafos, saltos
 * de línea, listas y enlaces {@code http}, {@code https} y {@code mailto}; cualquier otra etiqueta desaparece y queda su texto.
 * Se aplica siempre, también a lo que llega a mano: no se confía en el editor de la pantalla.
 */
@Component
public class TaskDescriptionSanitizer {
    /** Largo máximo del HTML recibido, antes de limpiarlo. */
    public static final int MAX_RAW_LENGTH = 100_000;
    /** Largo máximo del texto (especificación §4), contado como {@link #textLength}. */
    public static final int MAX_TEXT_LENGTH = 10_000;

    private static final Safelist SAFELIST = Safelist.none()
            .addTags("p", "br", "strong", "em", "ul", "ol", "li", "a")
            .addAttributes("a", "href")
            .addProtocols("a", "href", "http", "https", "mailto")
            // Los pone el limpiador: no se fían del cliente.
            .addEnforcedAttribute("a", "target", "_blank")
            .addEnforcedAttribute("a", "rel", "noopener noreferrer nofollow");

    private static final Document.OutputSettings OUTPUT = new Document.OutputSettings().prettyPrint(false);

    /**
     * @param html lo que llega del cliente; null o vacío quitan la descripción
     * @return el HTML limpio, o null si no queda texto
     * @throws KanbanException 400 {@code VALIDATION_ERROR} si pasa de {@link #MAX_RAW_LENGTH} en bruto o de
     *                         {@link #MAX_TEXT_LENGTH} caracteres de texto
     */
    public String sanitize(String html) {
        if (html == null || html.isEmpty()) return null;
        if (html.length() > MAX_RAW_LENGTH) throw KanbanException.badRequest(ErrorCode.VALIDATION_ERROR);
        // Sin dirección base: los enlaces relativos no pasan la comprobación del protocolo y pierden su href.
        Document dirty = Jsoup.parseBodyFragment(html, "");
        Document clean = new Cleaner(SAFELIST).clean(dirty);
        clean.outputSettings(OUTPUT);
        // Un enlace que se quedó sin dirección deja solo su texto.
        clean.body().select("a:not([href])").forEach(Element::unwrap);
        if (clean.body().text().isBlank()) return null;
        if (textLength(clean.body()) > MAX_TEXT_LENGTH) throw KanbanException.badRequest(ErrorCode.VALIDATION_ERROR);
        return clean.body().html();
    }

    /**
     * Caracteres de texto, igual que la pantalla ({@code shared/description-length.ts}): el texto de cada nodo, en
     * unidades UTF-16 (un emoji cuenta 2, como en JavaScript), y 1 por cada salto de línea; las etiquetas no cuentan.
     */
    static int textLength(Element root) {
        int[] total = {0};
        NodeTraversor.traverse((Node node, int depth) -> {
            if (node instanceof TextNode text) total[0] += text.getWholeText().length();
            else if (node instanceof Element element && element.nameIs("br")) total[0]++;
        }, root);
        return total[0];
    }
}
