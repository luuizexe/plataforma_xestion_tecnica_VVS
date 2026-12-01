# Medición de rendimiento con JETM

## Qué se mide

JETM (Java Execution Time Measurement Library) registra la duración de operaciones. En este proyecto solo se usa desde pruebas, con la dependencia `fm.void.jetm:jetm:1.2.3` en `pleste-server/pom.xml`; no instrumenta ni modifica el código de producción.

| Nivel | Prueba | Escenario medido | Comprobación funcional |
|---|---|---|---|
| Unidad | `SearchResourcePerformanceTest` | Búsqueda directa de plantillas con un DAO simulado y 2.000 plantillas. Cien muestras por escenario, separadas por caché fría/caliente. | Casos separados comprueban que ambos escenarios devuelven 2.000 resultados y que el p95 caliente no supera al frío en la misma ejecución. |
| Integración | `ServerPerformanceIT` | Peticiones HTTP autenticadas al servidor Spring en puerto aleatorio con H2. Cada endpoint tiene un caso funcional y otro que comprueba las respuestas de cinco muestras de calentamiento y cien medidas mientras registra latencias; además, 200 peticiones concurrentes a búsqueda con diez trabajadores. | Cada caso tiene un único assert. Los p95 son informativos; bajo carga, la tasa de error debe ser inferior al 1 % y no debe haber timeouts. |

Las mediciones unitarias aíslan el método de búsqueda y sus datos; las de integración incluyen el recorrido HTTP del servidor. En integración, la comprobación funcional de cada muestra se resume en un único assert fuera del bucle de medición; la latencia p95 no es un criterio de aceptación. El login requerido por los endpoints se realiza antes de comenzar cada prueba.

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

La prueba unitaria elimina la entrada de caché antes de cada muestra fría y precarga el resultado antes de las muestras calientes. Calcula p95 con el método de rango más cercano (`ceil(0,95 × n)`) y registra el valor junto a la tabla JETM. La integración descarta cinco peticiones de calentamiento y calcula p50, p95 y máximo sobre cien peticiones secuenciales. El escenario concurrente envía 200 peticiones a `/search/templates` con diez trabajadores y registra percentiles, errores y throughput. Las peticiones tienen un timeout de seguridad de diez segundos; el login previo queda fuera de la medición.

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

Estas cifras son resultados observados, no límites absolutos de aceptación. En aquella ejecución, las cien peticiones medidas de cada endpoint respondieron HTTP 200 sin timeouts. En carga, hubo 0 fallos de 200 peticiones (0 %) y ningún timeout; el throughput fue 180,95 solicitudes/s. El máximo previo de 948,327 ms en `/search/templates` correspondía a una ejecución de solo diez peticiones sin calentamiento; no constituía por sí solo un fallo p95. En la ejecución actual, con calentamiento, el p95 fue 42,048 ms y el máximo 59,501 ms.

Una ejecución unitaria dio p95 frío de 19,034 ms (+12,5 % frente a la referencia de 16,915 ms), lo que motivó repetirla. En la repetición el p95 fue 14,890 ms (-12,0 %), así que el aumento no se reprodujo. El p95 caliente actual fue 0,042 ms, frente a la referencia de 0,059 ms. Estas comparaciones describen las mediciones; no hacen fallar la build por un tiempo absoluto.

## Criterios automatizados y métricas informativas

| Criterio | Valor o referencia | Aplicación actual |
|---|---:|---|
| Búsqueda con caché caliente frente a fría (p95) | Relativo en la misma ejecución | Automatizado: el p95 caliente no debe superar al frío. |
| p95 de los endpoints HTTP | Solo informativo | Se registra con 100 muestras; no hay un límite absoluto que pueda fallar según la velocidad de la máquina. |
| Regresión frente a una línea base comparable | Máximo 20 % | Aún no automatizado: requiere guardar una línea base estable del mismo entorno y confirmación de la regresión en una segunda ejecución. |
| Errores bajo carga | Menos del 1 % | Automatizado con 200 peticiones concurrentes y diez trabajadores; la ejecución actual obtuvo 0/200. |
| Timeout por petición en integración | 10 s | Límite de seguridad para evitar peticiones colgadas; bajo carga, cualquier timeout falla la prueba. |
| Respuesta HTTP funcional | HTTP 200 | Automatizado por endpoint, tanto en el caso funcional como en las muestras medidas. |

Los percentiles HTTP se conservan para comparar ejecuciones, no como SLA ni como gate de build: dependen de la máquina, la JVM y la carga. Para investigar regresiones, comparar el p95 de la misma operación y el mismo estado de caché contra una línea base recogida en condiciones controladas; confirmar cualquier aumento superior al 20 % en una segunda ejecución. El escenario concurrente usa diez trabajadores y es una comprobación controlada, no una caracterización de carga de producción.

JETM registra tiempos, pero no decide por sí solo si son aceptables. El p95 unitario se compara entre caché fría y caliente dentro de la misma ejecución; no se exige un tiempo fijo. Un fallo de estado HTTP es funcional. El timeout de integración es un límite de seguridad amplio, no un umbral p95.

## Defectos funcionales y pruebas de unidad

Los defectos de búsqueda anotados en pruebas con `@Disabled` son hallazgos funcionales conocidos; no son fallos de rendimiento detectados por JETM. Incluyen problemas de parseo y validación de consultas, comparaciones de valores y paginación. Por ejemplo, las pruebas desactivadas de `SearchResourceTest` y `SearchResourceIT` describen que `searchUsers` no aplica `skip` y `count` en una búsqueda con caché fría.

Esas pruebas desactivadas no se ejecutan en las mediciones anteriores. Para investigar o corregir esos defectos hay que ejecutar/reactivar las pruebas funcionales correspondientes y atender sus asserts; las mediciones de rendimiento no los sustituyen.

## Limitaciones y protocolo

- Cien muestras permiten estimar p95 para las pruebas unitarias y las secuenciales de integración. El escenario de carga solo representa 200 peticiones con diez trabajadores; no caracteriza la capacidad máxima ni el comportamiento de producción.
- Los datos, la carga, la máquina, la JVM y el estado de caché afectan al resultado. Para comparar cambios se necesita una línea base y condiciones de ejecución controladas.
- Una muestra aislada lenta no es por sí sola un fallo; conservarla en el informe para poder investigarla.
- No clasificar como rendimiento un fallo funcional (contenido incorrecto o respuesta HTTP inesperada); debe conservar su propia aserción y diagnóstico.
