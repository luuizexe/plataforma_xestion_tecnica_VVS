# Medición de rendimiento con JETM

## Qué se mide

JETM (Java Execution Time Measurement Library) registra la duración de operaciones. En este proyecto solo se usa desde pruebas, con la dependencia `fm.void.jetm:jetm:1.2.3` en `pleste-server/pom.xml`; no instrumenta ni modifica el código de producción.

| Nivel | Prueba | Escenario medido | Comprobación funcional |
|---|---|---|---|
| Unidad | `SearchResourcePerformanceTest` | Búsqueda directa de plantillas con un DAO simulado y 2.000 plantillas. Cien muestras por escenario, separadas por caché fría/caliente. | Ambas llamadas devuelven 2.000 resultados y cumplen el límite p95 de su escenario. |
| Integración | `ServerPerformanceIT` | Peticiones HTTP autenticadas al servidor Spring en puerto aleatorio con H2. Cinco muestras de calentamiento y cien medidas por endpoint; además, 200 peticiones concurrentes a búsqueda con diez trabajadores. | Las peticiones medidas devuelven HTTP 200 y cumplen el p95 establecido; bajo carga, la tasa de error debe ser inferior al 1 %. |

Las mediciones unitarias aíslan el método de búsqueda y sus datos; las de integración incluyen el recorrido HTTP del servidor. El login requerido por los endpoints se realiza antes de comenzar a medir cada prueba.

## Ejecución

Desde la raíz del repositorio:

```bash
mvn -pl pleste-server -Dtest=SearchResourcePerformanceTest test
mvn -pl pleste-server -Dit.test=ServerPerformanceIT verify
```

Los informes de texto se escriben en:

```text
pleste-server/target/jetm-reports/unit-measurements.txt
pleste-server/target/jetm-reports/integration-measurements.txt
```

La prueba unitaria elimina la entrada de caché antes de cada muestra fría y precarga el resultado antes de las muestras calientes. Calcula p95 con el método de rango más cercano (`ceil(0,95 × n)`) y registra el valor junto a la tabla JETM. La integración descarta cinco peticiones de calentamiento y calcula p50, p95 y máximo sobre cien peticiones secuenciales. El escenario concurrente envía 200 peticiones a `/search/templates` con diez trabajadores y registra percentiles, errores y throughput. Las peticiones de calentamiento y medición tienen un timeout de dos segundos; el login previo queda fuera de la medición.

## Resultados observados

Ejecuciones locales del 01/12/2026. Las pruebas unitarias resumen cien muestras por escenario; integración, cien peticiones medidas tras cinco de calentamiento por endpoint y 200 peticiones concurrentes en el escenario de carga. Los tiempos están expresados en milisegundos.

| Nivel | Operación | Muestras | Media (ms) | p50 (ms) | p95 (ms) | Máximo (ms) | Throughput (req/s) | Fallos |
|---|---|---:|---:|---:|---:|---:|---:|---:|
| Unidad | Búsqueda de plantillas, caché fría | 100 | 6,744 | — | 14,890 | 32,439 | — | — |
| Unidad | Búsqueda de plantillas, caché caliente | 100 | 0,038 | — | 0,042 | 0,464 | — | — |
| Integración | `GET /components` | 100 | 51,888 | 51,555 | 61,252 | 72,620 | — | 0/100 |
| Integración | `GET /search/templates` | 100 | 29,588 | 27,810 | 42,048 | 59,501 | — | 0/100 |
| Integración | `GET /templates` | 100 | 37,814 | 36,299 | 48,346 | 52,042 | — | 0/100 |
| Integración | `GET /users` | 100 | 41,485 | 39,493 | 56,126 | 66,573 | — | 0/100 |
| Integración bajo carga | `GET /search/templates` (10 concurrentes) | 200 | — | 49,926 | 86,594 | 132,762 | 180,95 | 0/200 |

Los p95 unitarios y secuenciales quedaron por debajo de sus umbrales absolutos. Las cien peticiones medidas de cada endpoint respondieron HTTP 200 sin timeouts. En carga, hubo 0 fallos de 200 peticiones (0 %) y ningún timeout; el throughput fue 180,95 solicitudes/s. El máximo previo de 948,327 ms en `/search/templates` correspondía a una ejecución de solo diez peticiones sin calentamiento; no constituía por sí solo un fallo p95. En la ejecución actual, con calentamiento, el p95 fue 42,048 ms y el máximo 59,501 ms.

Una ejecución unitaria dio p95 frío de 19,034 ms (+12,5 % frente a la referencia de 16,915 ms), lo que el criterio clasifica como posible regresión y motivó repetirla. En la repetición el p95 fue 14,890 ms (-12,0 %), así que el aumento no se reprodujo; ambas mediciones cumplen el límite absoluto de 25 ms. El p95 caliente actual fue 0,042 ms, por debajo de la referencia de 0,059 ms. La referencia de integración no tenía p95, así que no puede calcularse una variación relativa para esos endpoints.

## Umbrales iniciales

| Criterio | Umbral inicial | Aplicación actual |
|---|---:|---|
| Búsqueda con caché caliente (p95) | 0,10 ms | Automatizado en `SearchResourcePerformanceTest` con 100 muestras. |
| Búsqueda con caché fría (p95) | 25 ms | Automatizado en `SearchResourcePerformanceTest` con 100 muestras. |
| `GET /components` (p95) | 350 ms | Automatizado en `ServerPerformanceIT` con 100 muestras después del calentamiento. |
| `GET /search/templates` (p95) | 750 ms | Automatizado en `ServerPerformanceIT` con 100 muestras después del calentamiento. |
| `GET /templates` (p95) | 200 ms | Automatizado en `ServerPerformanceIT` con 100 muestras después del calentamiento. |
| `GET /users` (p95) | 180 ms | Automatizado en `ServerPerformanceIT` con 100 muestras después del calentamiento. |
| Regresión frente a una línea base comparable | Máximo 20 % | Aún no automatizado: requiere guardar una línea base estable del mismo entorno y confirmación de la regresión en una segunda ejecución. |
| Errores bajo carga | Menos del 1 % | Automatizado con 200 peticiones concurrentes y diez trabajadores; la ejecución actual obtuvo 0/200. |
| Timeout por petición en integración | 2 s | Automatizado en `ServerPerformanceIT`; cualquier timeout falla la petición. |
| Excepciones inesperadas / respuestas HTTP no previstas | 0 | Automatizado: la prueba falla ante excepción o respuesta distinta de HTTP 200. |

Estos son objetivos iniciales de rendimiento, no un SLA de producción. Para aplicar el límite de regresión, comparar el p95 de la misma operación y el mismo estado de caché contra una línea base recogida en condiciones controladas; investigar una regresión superior al 20 % si se reproduce en una segunda ejecución. El escenario concurrente usa diez trabajadores y es una comprobación controlada, no una caracterización de carga de producción.

JETM registra tiempos, pero no decide por sí solo si son aceptables. Las aserciones JUnit hacen fallar la prueba si se supera un límite p95. Un fallo de estado HTTP es funcional, mientras que exceder el límite de latencia o el timeout es un fallo de rendimiento.

## Defectos funcionales y pruebas de unidad

Los defectos de búsqueda anotados en pruebas con `@Disabled` son hallazgos funcionales conocidos; no son fallos de rendimiento detectados por JETM. Incluyen problemas de parseo y validación de consultas, comparaciones de valores y paginación. Por ejemplo, las pruebas desactivadas de `SearchResourceTest` y `SearchResourceIT` describen que `searchUsers` no aplica `skip` y `count` en una búsqueda con caché fría.

Esas pruebas desactivadas no se ejecutan en las mediciones anteriores. Para investigar o corregir esos defectos hay que ejecutar/reactivar las pruebas funcionales correspondientes y atender sus asserts; las mediciones de rendimiento no los sustituyen.

## Limitaciones y protocolo

- Cien muestras permiten estimar p95 para las pruebas unitarias y las secuenciales de integración. El escenario de carga solo representa 200 peticiones con diez trabajadores; no caracteriza la capacidad máxima ni el comportamiento de producción.
- Los datos, la carga, la máquina, la JVM y el estado de caché afectan al resultado. Para comparar cambios se necesita una línea base y condiciones de ejecución controladas.
- Una muestra aislada lenta no es por sí sola un fallo si el p95 y el timeout cumplen sus límites; conservarla en el informe para poder investigarla.
- No clasificar como rendimiento un fallo funcional (contenido incorrecto o respuesta HTTP inesperada); debe conservar su propia aserción y diagnóstico.
