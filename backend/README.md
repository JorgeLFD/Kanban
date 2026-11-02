# kanban-backend

Backend del proyecto Kanban. API REST construida con Spring Boot 4.1.2 y Java 25.

Para instrucciones de arranque, activación del entorno y gestión de servicios,
consulta el [README principal](../README.md).

---

## Tecnologías

| Tecnología | Versión | Función |
|---|---|---|
| Java | 25.0.5.0.3 | Lenguaje |
| Spring Boot | 4.1.2 | Framework principal |
| Spring Web (Tomcat embebido) | gestionado por SB | API REST |
| Spring Data JPA / Hibernate | 7.4.x | Persistencia |
| Bean Validation | gestionado por SB | Validación de entradas |
| Spring Boot Actuator | gestionado por SB | Endpoints de salud |
| Flyway | 10.x | Migraciones de base de datos |
| PostgreSQL 16 | — | Base de datos (vía Docker) |
| Driver JDBC PostgreSQL | gestionado por SB | Conexión a BD (scope runtime) |
| JUnit 5 + Mockito | gestionado por SB | Pruebas |
| Maven | 3.10.0 (via Wrapper 3.3.4) | Compilación sin Maven global |

---

## Variables de entorno

El backend no contiene credenciales en el código. Todas las conexiones
se configuran mediante variables de entorno, definidas en el archivo `.env`
de la raíz del proyecto.

Copia la plantilla y edita los valores antes de arrancar:

```powershell
# Desde la raiz del proyecto:
copy .env.example .env
```

Variables necesarias:

| Variable | Descripción | Valor por defecto |
|---|---|---|
| `DB_HOST` | Host de PostgreSQL | `localhost` |
| `DB_PORT` | Puerto de PostgreSQL | `5432` |
| `DB_NAME` | Nombre de la base de datos | `kanban` |
| `DB_USER` | Usuario de PostgreSQL | `kanban` |
| `DB_PASSWORD` | Contraseña de PostgreSQL | *(sin valor por defecto — obligatoria)* |

Nota: `DB_HOST`, `DB_PORT`, `DB_NAME` y `DB_USER` tienen valores por defecto
en `application.yml`. `DB_PASSWORD` no tiene valor por defecto intencionadamente:
si no está definida, Spring Boot falla al arrancar de forma explícita.

> `.env` está excluido de Git por `.gitignore` y nunca debe versionarse.

---

## Migraciones de base de datos (Flyway)

Flyway gestiona el esquema de la base de datos. **Hibernate no crea ni modifica
tablas** (`ddl-auto: validate`): solo comprueba que el esquema coincide con
las entidades JPA definidas en el código.

Los scripts de migración se encuentran en:

```
backend/src/main/resources/db/migration/
```

Convención de nombres obligatoria: `V{número}__{descripción}.sql`

| Script | Contenido |
|---|---|
| `V1__init.sql` | Tabla provisional de verificación de Flyway |

Las migraciones funcionales (usuarios, tableros, tareas…) se añadirán
a partir del Hito 1, cuando diseñemos el modelo de datos.

**Reglas importantes:**
- Nunca modifiques un script ya aplicado a una base de datos.
- Cada cambio de esquema requiere un nuevo archivo con el número siguiente.
- Flyway mantiene su propio registro en la tabla `flyway_schema_history`.

---

## Endpoint de salud

Spring Boot Actuator expone dos endpoints:

| Endpoint | Descripción |
|---|---|
| `GET /actuator/health` | Estado de la aplicación y sus componentes |
| `GET /actuator/info` | Información de la aplicación (nombre, versión) |

Ejemplo de respuesta de `/actuator/health` con PostgreSQL conectado:

```json
{
  "status": "UP",
  "components": {
    "db": {
      "status": "UP",
      "details": {
        "database": "PostgreSQL",
        "validationQuery": "isValid()"
      }
    },
    "diskSpace": { "status": "UP" },
    "livenessState": { "status": "UP" },
    "readinessState": { "status": "UP" },
    "ping": { "status": "UP" }
  }
}
```

Solo se exponen `health` e `info`. Los endpoints sensibles (`env`, `beans`,
`heapdump`, etc.) están desactivados.

> En producción, `show-details` debe cambiarse de `always` a `when-authorized`
> para no exponer detalles de la BD sin autenticación.

---

## Configuración JPA destacada

| Propiedad | Valor | Motivo |
|---|---|---|
| `spring.jpa.hibernate.ddl-auto` | `validate` | Hibernate solo valida, nunca crea ni modifica tablas |
| `spring.jpa.open-in-view` | `false` | Evita mantener conexiones abiertas durante el ciclo HTTP completo |
| `spring.flyway.baseline-on-migrate` | `false` | Falla si la BD tiene tablas sin historial Flyway (evita migraciones incorrectas) |

---

## Estructura del código fuente

```
backend/
├── src/
│   ├── main/
│   │   ├── java/com/kanban/
│   │   │   └── KanbanApplication.java        # Punto de entrada
│   │   └── resources/
│   │       ├── application.yml               # Configuracion principal
│   │       └── db/migration/
│   │           └── V1__init.sql              # Migracion inicial (provisional)
│   └── test/
│       └── java/com/kanban/
│           └── KanbanApplicationTests.java   # Test de arranque del contexto
├── .mvn/wrapper/
│   └── maven-wrapper.properties             # Apunta a Maven 3.10.0
├── mvnw.cmd                                 # Maven Wrapper para Windows
├── mvnw                                     # Maven Wrapper para Unix
└── pom.xml                                  # Definicion del proyecto Maven
```

Los paquetes funcionales (`auth`, `users`, `boards`, `tasks`, etc.)
se crearán en los hitos siguientes.
