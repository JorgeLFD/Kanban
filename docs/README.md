# Índice de documentación — Kanban

## Fuentes de verdad

| Documento | Propósito | Estado | Autoridad |
|---|---|---|---|
| [`hito-2a-especificacion-funcional-v0.4.md`](hito-2a-especificacion-funcional-v0.4.md) | Requisitos funcionales del Hito 2a | Aprobado | Fuente de verdad funcional |
| [`hito-2a-incremento-1-diseno-tecnico-rev-3.4.md`](hito-2a-incremento-1-diseno-tecnico-rev-3.4.md) | Arquitectura, persistencia, transacciones, concurrencia y sincronización del Hito 2a | Aprobado como referencia técnica | Fuente de verdad técnica heredada |
| [`hito-2b-especificacion-funcional-v1.0.md`](hito-2b-especificacion-funcional-v1.0.md) | Requisitos funcionales del Hito 2b: miembros y permisos por tablero | Aprobado (27/11/2026) | Fuente de verdad funcional del Hito 2b; prevalece sobre v0.4 §9 en las reglas de permisos |
| [`hito-2b-diseno-tecnico.md`](hito-2b-diseno-tecnico.md) | Diseño técnico del Hito 2b (unidad 2b-0): permisos en `board_member` y migración V10, comprobación en un solo sitio, REST de miembros, tiempo real, pantalla y plan de pruebas | **Aprobado** (27/11/2026) | Referencia técnica del Hito 2b |

## Referencia técnica definitiva del Incremento 4

| Documento | Propósito | Estado | Autoridad |
|---|---|---|---|
| [`hito-2a-incremento-4-diseno-tecnico-rev-18.md`](hito-2a-incremento-4-diseno-tecnico-rev-18.md) | Revisión 18: auditoría global y protocolo definitivo de locks, concurrencia, posiciones, restauración y pruebas | **APROBADA — REFERENCIA TÉCNICA DEFINITIVA** | Sustituye a Rev1–Rev17 y constituye la referencia para la implementación |

## Documentos de apoyo

| Documento | Propósito | Estado |
|---|---|---|
| [`TECHNICAL_BACKLOG.md`](TECHNICAL_BACKLOG.md) | Decisiones históricas, limitaciones y trabajo técnico aplazado | Documento de apoyo; cada entrada conserva su propio estado |
| [`ADR-001-coordinacion-por-tablero.md`](ADR-001-coordinacion-por-tablero.md) | Coordinación exclusiva por tablero en escrituras y lecturas sin locks; `position` fuera de `@Version`; `TASK_NOT_FOUND`; borrado con recuento confirmado; prioridad de corte vertical | **APROBADA** (24/11/2026). Prevalece sobre Rev18 y Bloque 1 en lo que sustituye |
| [`ADR-002-modelo-de-trabajo.md`](ADR-002-modelo-de-trabajo.md) | Reparto de trabajo: Claude implementa el núcleo, Cline lo mecánico, una unidad por sesión | **APROBADA** (25/11/2026) |
| [`ADR-004-roles-de-plataforma.md`](ADR-004-roles-de-plataforma.md) | Administrador de la plataforma frente a propietario de tablero; el rol de una cuenta no cambia nunca; el alta de usuarios por el administrador se queda | **APROBADA** (27/11/2026) |
| [`cline/`](cline/) | Prompts de UC-01 para Cline (v3, UC-01b, UC-01c) | Histórico. UC-01 la termina Claude (ADR-002). La Fase 0 de UC-01 v3 sigue siendo el protocolo de entorno de pruebas |
| [`AUDITORIA-2026-11-24.md`](AUDITORIA-2026-11-24.md) | Auditoría técnica de arquitectura, diseño y código (hallazgos H1–H19, mejoras R1–R6) | Propuesta pendiente de revisión; no autoriza implementación por sí sola |

## Convenciones de estado

- **Aprobado:** puede utilizarse como fuente normativa.
- **Propuesta pendiente de revisión:** describe una solución para discutir; no autoriza implementación por sí sola.
- **Implementado:** afirmación que debe contrastarse con el código y las pruebas actuales.
- **Pendiente:** trabajo identificado que no debe darse por realizado.
- **Obsoleto o sustituido:** documento que no debe utilizarse como fuente de verdad.

## Auditoría documental

En la auditoría inicial del 15/11/2026 se encontraron documentos Markdown históricos en `docs/`; las revisiones 1–17 del Incremento 4 fueron sustituidas por la Rev. 18, que constituye la referencia técnica definitiva. No se encontraron duplicados exactos de las dos fuentes aprobadas. El backlog contiene decisiones de etapas anteriores y no sustituye a la especificación funcional v0.4 ni a la Rev. 3.4 cuando existe una diferencia de alcance.

Los artefactos del Hito 2a que aparecen como no versionados en Git se describen en el informe de estado del diseño de Incremento 4; este índice no cambia su situación de versionado.