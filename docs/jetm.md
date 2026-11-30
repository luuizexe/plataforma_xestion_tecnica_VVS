# Medición de rendimiento del servidor con JETM

## Alcance y requisitos

JETM (Java Execution Time Measurement Library) registra tiempos; no detecta bugs funcionales ni sustituye JUnit, JaCoCo, SpotBugs, ArchUnit o PIT. Se usa solo en tests con `fm.void.jetm:jetm:1.2.3`; no requiere instrumentación ni cambios en `src/main`.

| Requisito no funcional | Nivel y clase | Qué se mide |
|---|---|---|
| `NFR-REND-UNIT`: tiempo de búsqueda de plantillas sobre un catálogo representativo, distinguiendo búsqueda fría y acceso en caché | Unidad: `SearchResourcePerformanceTest` | Llamada directa a `SearchResource.searchTemplates`, con DAO simulado y 2.000 plantillas |
| `NFR-REND-SYSTEM`: latencia observable de endpoints representativos con el servidor en ejecución | Integración: `ServerPerformanceIT` | Diez peticiones HTTP autenticadas por endpoint (`/templates`, `/components`, `/users`, `/search/templates`) en un servidor Spring con puerto aleatorio |

La prueba unitaria mide el método directamente con el DAO aislado; la de integración mide el recorrido HTTP real. La ubicación y convención `*IT.java` siguen la organización de `ServerArchitectureIT.java`.

No existe un SLA ni un umbral de latencia acordado. Las mediciones siguientes son observaciones de una ejecución local, no criterios de aceptación ni prueba concluyente de regresión.

## Ejecución

Desde la raíz del repositorio, ejecutar las pruebas por nivel:

```bash
mvn -pl pleste-server -Dtest=SearchResourcePerformanceTest test
mvn -pl pleste-server -Dit.test=ServerPerformanceIT verify
```

La salida queda separada por nivel:

```text
target/jetm-reports/unit-measurements.txt
target/jetm-reports/integration-measurements.txt
```

Para ejecutar todo el conjunto unitario y de integración:

```bash
mvn -pl pleste-server verify
```

## Resultados observados

Cada fila resume diez muestras JETM. Los tiempos se expresan en milisegundos; mínimos y máximos ayudan a mostrar la variación durante la ejecución.

| Nivel | Operación | Media (ms) | Mínimo (ms) | Máximo (ms) |
|---|---|---:|---:|---:|
| Unidad | Búsqueda de plantillas, caché fría | 2,149 | 1,614 | 3,847 |
| Unidad | Búsqueda de plantillas, caché caliente | 0,006 | 0,002 | 0,031 |
| Integración | `GET /components` | 13,736 | 9,729 | 38,389 |
| Integración | `GET /search/templates` | 18,202 | 7,505 | 97,157 |
| Integración | `GET /templates` | 13,999 | 12,222 | 18,745 |
| Integración | `GET /users` | 11,043 | 8,820 | 14,846 |

En esta ejecución, la búsqueda con resultado en caché tuvo una media mucho menor que la búsqueda fría (0,006 ms frente a 2,149 ms). Las medias de las peticiones HTTP estuvieron entre 11 y 18 ms; los máximos, en particular en la búsqueda HTTP, muestran variabilidad y no deben interpretarse como una latencia estable. Estos datos describen una única ejecución local con H2 y no constituyen una garantía ni una línea base de rendimiento.

## Interpretación y protocolo ante fallos

- Cada prueba tiene un único assert para verificar la respuesta funcional mínima; la medición se recoge incluso si una llamada falla. JETM reporta muestras y estadísticos (media, mínimo, máximo y total).
- Si un assert falla por comportamiento del servidor, confirmar primero que no sea configuración o datos de prueba. Desactivar solo la prueba afectada con `@Disabled("Bug conocido: ...")` y registrar síntoma, causa, explicación y solución propuesta en el seguimiento de defectos del proyecto.
- No se corrige código de producción como parte de esta actividad. No desactivar pruebas por errores de instrumentación, configuración o datos de prueba; corregir el test/harness o dejar explícito el bloqueo.
- Las pruebas preexistentes con `@Disabled` no se ejecutan. Sus defectos, compilados a partir de anotaciones y resultados documentados, no se presentan como errores detectados por JETM.
