# ADR-002 — Modelo de trabajo: Claude implementa el núcleo, Cline lo mecánico

- **Estado:** APROBADA por el Product Owner el 25/11/2026.
- **Sustituye a:** el reparto de tres papeles vigente hasta UC-01 (ChatGPT como asesor, PO, Cline como desarrollador).

## Contexto

Hasta ahora la consultoría escribía especificaciones y prompts detallados, y Cline implementaba con un modelo inferior. Ahora la consultoría la hace Claude, que es el único recurso que consume tokens de pago.

En UC-01 esto resultó caro:
- 52 KB de prompts para unas 400 líneas de producción modificadas y 390 de pruebas;
- cuatro rondas de corrección: PARADA 2 rechazada, UC-01b incompleta, UC-01c detenida y H21;
- una sesión que llegó a más de 540.000 tokens de contexto, que se repiten en cada mensaje.

El gasto principal no fue escribir código. Fue traducir decisiones a prompts, verificar lo que Cline afirmaba y corregir resultados.

## Decisión

1. **Claude implementa** el código con lógica delicada, y sus pruebas: concurrencia, transacciones, posiciones, archivado y restauración, autorización, contratos de error y reglas de negocio.
2. **Cline hace el trabajo mecánico y fácil de verificar:** componentes y pantallas Angular que sigan un patrón ya escrito, DTOs, textos y mensajes, renombrados y tareas de documentación rutinarias. Sus encargos son prompts cortos, de 5 a 15 líneas, sin fases ni tablas.
3. **Una unidad de trabajo por sesión de Claude.** Cada sesión arranca leyendo `docs/PROJECT_STATUS.md` y las ADR necesarias, no el historial anterior. Al terminar la unidad, se actualiza `PROJECT_STATUS.md` y se cierra la sesión.
4. **Documentación mínima:**
   - una ADR corta por decisión;
   - `PROJECT_STATUS.md` al día;
   - el código y sus pruebas como especificación.

   No se escriben más auditorías ni prompts largos, salvo que el PO lo pida.
5. **El Product Owner** sigue decidiendo el producto, las prioridades y las autorizaciones de commit y publicación. Claude no hace commit ni push sin su autorización expresa.
6. **Pruebas de backend:** siempre en el PostgreSQL temporal aislado (UC-01 v3, Fase 0), nunca contra `kanban_test`.
7. **Implementado no es validado.** Se sigue distinguiendo entre implementado, probado, validado, consolidado y publicado.

## Consecuencias

- Menos tokens en coordinación y en rondas de corrección. El coste se concentra en escribir y probar código.
- Los prompts de `docs/cline/` de UC-01 quedan como histórico. UC-01 la termina Claude.
- Si una tarea mecánica de Cline sale mal dos veces, se reasigna a Claude en lugar de escribir un prompt más detallado.
