package com.kanban.boards;

import com.kanban.boards.service.TaskDescriptionSanitizer;
import com.kanban.shared.exception.ErrorCode;
import com.kanban.shared.exception.KanbanException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Limpieza de la descripción (diseño técnico del Hito 3, §8.1 y plan de pruebas de 3-1; criterio 2). */
class TaskDescriptionSanitizerTest {
    private static final String REL = "rel=\"noopener noreferrer nofollow\" target=\"_blank\"";
    private final TaskDescriptionSanitizer sanitizer = new TaskDescriptionSanitizer();

    @Test
    void conservaElFormatoPermitido() {
        String html = "<p><strong>Negrita</strong> y <em>cursiva</em><br>otra línea</p>"
                + "<ul><li>uno</li><li>dos</li></ul><ol><li>primero</li></ol>";
        assertThat(sanitizer.sanitize(html)).isEqualTo(html);
    }

    @Test
    void losEnlacesPermitidosLlevanTargetYRelPuestosPorElServidor() {
        assertThat(sanitizer.sanitize("<p><a href=\"https://example.com/a?b=1\">web</a></p>"))
                .isEqualTo("<p><a href=\"https://example.com/a?b=1\" " + REL + ">web</a></p>");
        assertThat(sanitizer.sanitize("<p><a href=\"http://example.com\">http</a></p>"))
                .isEqualTo("<p><a href=\"http://example.com\" " + REL + ">http</a></p>");
        assertThat(sanitizer.sanitize("<p><a href=\"mailto:ana@example.com\">correo</a></p>"))
                .isEqualTo("<p><a href=\"mailto:ana@example.com\" " + REL + ">correo</a></p>");
        // Lo que mande el cliente en target y rel no cuenta.
        assertThat(sanitizer.sanitize("<p><a href=\"https://example.com\" target=\"_self\" rel=\"opener\">x</a></p>"))
                .isEqualTo("<p><a href=\"https://example.com\" " + REL + ">x</a></p>");
    }

    @Test
    void quitaScriptsEventosYEstilosYDejaElTexto() {
        assertThat(sanitizer.sanitize("<p>Hola<script>alert(1)</script></p>")).isEqualTo("<p>Hola</p>");
        assertThat(sanitizer.sanitize("<p onclick=\"alert(1)\" style=\"color:red\">Hola</p>")).isEqualTo("<p>Hola</p>");
        assertThat(sanitizer.sanitize("<p><img src=x onerror=alert(1)>Hola</p>")).isEqualTo("<p>Hola</p>");
        assertThat(sanitizer.sanitize("<style>p{color:red}</style><p>Hola</p>")).isEqualTo("<p>Hola</p>");
        assertThat(sanitizer.sanitize("<iframe src=\"https://example.com\"></iframe><p>Hola</p>")).isEqualTo("<p>Hola</p>");
        assertThat(sanitizer.sanitize("<svg onload=alert(1)><circle/></svg><p>Hola</p>")).isEqualTo("<p>Hola</p>");
        assertThat(sanitizer.sanitize("<table><tr><td>celda</td></tr></table>")).isEqualTo("celda");
        assertThat(sanitizer.sanitize("<p><span style=\"font-size:40px\"><b>grande</b></span></p>")).isEqualTo("<p>grande</p>");
        assertThat(sanitizer.sanitize("<h1>Título</h1>")).isEqualTo("Título");
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "javascript:alert(1)",
            "JAVASCRIPT:alert(1)",
            " javascript:alert(1)",
            "java\tscript:alert(1)",
            "&#106;avascript:alert(1)",
            "javascript&colon;alert(1)",
            "data:text/html;base64,PHNjcmlwdD5hbGVydCgxKTwvc2NyaXB0Pg==",
            "vbscript:msgbox(1)",
            "/relativo",
            "relativo.html",
            "//example.com/sin-protocolo",
            "ftp://example.com"
    })
    void unEnlaceNoPermitidoPierdeLaDireccionYQuedaSuTexto(String href) {
        assertThat(sanitizer.sanitize("<p><a href=\"" + href + "\">pulsa</a></p>")).isEqualTo("<p>pulsa</p>");
    }

    @Test
    void vaciaOSinTextoEsSinDescripcion() {
        assertThat(sanitizer.sanitize(null)).isNull();
        assertThat(sanitizer.sanitize("")).isNull();
        assertThat(sanitizer.sanitize("<p></p>")).isNull();
        assertThat(sanitizer.sanitize("<p>   </p><p><br></p>")).isNull();
        assertThat(sanitizer.sanitize("<script>alert(1)</script>")).isNull();
    }

    @Test
    void cuentaDiezMilCaracteresDeTextoYRechazaUnoMas() {
        String justo = "<p><strong>" + "a".repeat(5_000) + "</strong>" + "b".repeat(5_000) + "</p>";
        assertThat(sanitizer.sanitize(justo)).isEqualTo(justo);
        assertValidationError(() -> sanitizer.sanitize("<p>" + "a".repeat(10_001) + "</p>"));
    }

    @Test
    void lasEtiquetasNoCuentanYCadaSaltoDeLineaCuentaUno() {
        // 5 000 letras en listas y, en un párrafo, 4 999 letras y un salto: 10 000 justos, con un HTML mucho más largo.
        String html = "<ul>" + "<li>a</li>".repeat(5_000) + "</ul><p>" + "b".repeat(4_998) + "<br>c</p>";
        assertThat(html.length()).isGreaterThan(50_000);
        assertThat(sanitizer.sanitize(html)).isNotNull();
        assertValidationError(() -> sanitizer.sanitize("<p>" + "a".repeat(9_999) + "<br>b</p>"));
    }

    @Test
    void unEmojiCuentaDosComoEnJavaScript() {
        String emoji = "😀"; // 2 unidades UTF-16
        assertThat(sanitizer.sanitize("<p>" + emoji.repeat(5_000) + "</p>")).isNotNull();
        assertValidationError(() -> sanitizer.sanitize("<p>" + emoji.repeat(5_000) + "a</p>"));
    }

    @Test
    void masDeCienMilCaracteresEnBrutoSeRechazanAntesDeLimpiar() {
        String html = "<p>a</p>" + "<i></i>".repeat(15_000);
        assertThat(html.length()).isGreaterThan(TaskDescriptionSanitizer.MAX_RAW_LENGTH);
        assertValidationError(() -> sanitizer.sanitize(html));
    }

    private static void assertValidationError(Runnable call) {
        assertThatThrownBy(call::run).isInstanceOfSatisfying(KanbanException.class,
                ex -> assertThat(ex.getCode()).isEqualTo(ErrorCode.VALIDATION_ERROR));
    }
}
