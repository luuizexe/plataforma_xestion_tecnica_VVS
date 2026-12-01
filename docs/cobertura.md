# Análisis de cobertura (JaCoCo)

## Cómo se mide

La cobertura se mide con JaCoCo 0.8.15, configurado en `pleste-server/pom.xml`. Al ejecutar `mvn verify` en `pleste-server` se generan tres informes:

| Informe | Pruebas que incluye | Ubicación |
|---|---|---|
| Unidad | `*Test.java`, ejecutadas por Surefire | `target/site/jacoco/index.html` |
| Integración | `*IT.java`, ejecutadas por Failsafe | `target/site/jacoco-it/index.html` |
| Total | Unión de las dos ejecuciones | `target/site/jacoco-merged/index.html` |

Salvo que se diga lo contrario, las cifras de este documento son del informe **total**.

Fuera de la medición quedan:

- **Las clases que genera ANTLR a partir de `Find.g4`** (`FindLexer`, `FindParser`, `FindBaseListener`…), excluidas en el `pom.xml` con el patrón `gal/udc/fic/prperez/pleste/service/Find*`. Es código generado: no lo escribimos ni lo mantenemos nosotros, y probarlo sería probar ANTLR. La clase propia `search.FindListener` sí se mide.
- **Las interfaces de los DAO** (`SQLUserDao`, `SQLTokenDao`…), que no aparecen porque no tienen código propio: Spring Data JPA genera su implementación en tiempo de ejecución.

Estado medido el 01/12/2026 sobre `main` en el commit `3fd525d`, con las pruebas de las cuatro áreas ya integradas: componentes (Luis), usuarios y autenticación (Javi), plantillas (Mario) y búsqueda y caché (Nico).

Los errores encontrados **no se han corregido**: el código de producción es el original y las pruebas que los detectan están desactivadas con `@Disabled`, con el motivo del fallo y su issue. Se ejecutan 1045 pruebas (914 unitarias y 131 de integración), de las que 128 están desactivadas por esa razón (106 unitarias y 22 de integración). Las líneas que solo recorren esas pruebas aparecen como no cubiertas.

## Resumen

| Ejecución | Líneas | Ramas | Instrucciones |
|---|---|---|---|
| Solo unidad | 92,8 % (958/1032) | 90,3 % (336/372) | 92,8 % |
| Solo integración | 68,0 % (702/1032) | 49,7 % (185/372) | 63,1 % |
| **Total** | **94,1 % (971/1032)** | **91,4 % (340/372)** | **93,8 %** |

Por área de trabajo:

| Área | Responsable | Líneas | Ramas |
|---|---|---|---|
| Usuarios y autenticación | Javi | 98,6 % (139/141) | 91,9 % (57/62) |
| Componentes y campos | Luis | 94,3 % (266/282) | 89,5 % (68/76) |
| Plantillas | Mario | 84,0 % (137/163) | 65,4 % (34/52) |
| Búsqueda y caché | Nico | 96,3 % (343/356) | 99,4 % (169/170) |
| Código común (arranque, errores, DAO factory) | — | 95,6 % (86/90) | 100 % (12/12) |

Evolución del total:

| Momento | Líneas | Ramas |
|---|---|---|
| 23/11, sin las pruebas de búsqueda | 79,9 % | 56,2 % |
| **01/12, con todas las áreas** | **94,1 %** | **91,4 %** |

## Qué significan estos números

- **Las pruebas de búsqueda explican casi toda la subida.** Esa área pasa de 55,3 % a 96,3 % de líneas y de 22,4 % a 99,4 % de ramas. Las clases de búsqueda (`TestIn`, `TestString`, `TestNumber.Operator`) son casi todo `switch` y condiciones encadenadas, así que antes, con tres pruebas, se ejecutaban muchas líneas pero pocas ramas. Ahora hay pruebas parametrizadas por operador y por tipo de campo, y todas esas clases están al 100 %.
- **De las 61 líneas sin cubrir, 49 solo las recorren pruebas desactivadas por un error conocido o no se pueden alcanzar.** Las otras 12 son casos concretos de componentes que todavía no tienen prueba; en plantillas lo pendiente son ramas, no líneas enteras (ver [Clases pendientes de una prueba](#clases-pendientes-de-una-prueba)).
- **Las pruebas de integración aportan poco a la cobertura, pero mucho a la detección de errores.** Ejecutadas solas cubren el 68 %, y sobre las unitarias solo añaden 13 líneas, todas de `ComponentResource`. Aun así, encontraron fallos **en líneas que las pruebas unitarias ya cubrían**: el error de clave foránea al borrar un usuario ([#17](https://github.com/luuizexe/plataforma_xestion_tecnica_VVS/issues/17)) solo aparece con una base de datos real, el login con un token caducado ([#18](https://github.com/luuizexe/plataforma_xestion_tecnica_VVS/issues/18)) solo falla al combinar dos condiciones que las pruebas unitarias comprobaban por separado, y la consulta global por nombre de campo ([#3](https://github.com/luuizexe/plataforma_xestion_tecnica_VVS/issues/3)) solo falla con varios componentes guardados.
- **El 100 % de cobertura no garantiza que el código esté bien probado.** Una línea cuenta como cubierta aunque ningún assert compruebe su resultado. La calidad de las pruebas se mide aparte con pruebas de mutación ([mutacion.md](mutacion.md)).

## Justificación clase por clase

### Clases al 100 % de líneas y ramas

- **Usuarios y autenticación:** `UsersResource`, `User`, `Token`, `Roles`, `IllegalActionForUserException`, `UserAlreadyExistsException`, `UserNotFoundException`.
- **Componentes:** `DatetimeField`, `LinkField`, `NumberField`, `TextField`, `ComponentFieldInvalidValueException`, `ComponentFieldIsMandatoryException`, `ComponentFieldNotFoundException`, `ComponentNotFoundException`.
- **Plantillas:** `FieldTypes`, `TemplateAlreadyExistsException`, `TemplateExceptionTemplate`, `TemplateNotFoundException`, `TemplateStillInUseException`, `TemplateFieldAlreadyExistsException`, `TemplateFieldNotFoundException`.
- **Búsqueda:** `JSONString`, `JSONDatetime`, `ParseSearchException`, `search.AndNode`, `OrNode`, `BinaryNode`, `Node`, `RootNode`, `EntityFactory`, `Properties`, `TestIn`, `TestString`, `TestNumber`, `TestNumber.Operator`.
- **Común:** `DataLoader`, `OpenApiResource`, `SQLDaoFactoryUtil`, `RESTException`, `RESTExceptionSerializable`.

### Código que no se puede alcanzar

| Clase | Qué falta | Por qué no se cubre |
|---|---|---|
| `Application` | `main()`, líneas 25-26 | Es el punto de entrada que llama la JVM al arrancar el `.jar`. Las pruebas levantan el contexto con `@SpringBootTest`, que no pasa por `main`. Ejecutarlo desde una prueba arrancaría un segundo servidor en el puerto 80 con la configuración de PostgreSQL de producción. Lo que hace `main` (crear el contexto y registrar el servlet de Jersey) sí se ejecuta en todas las pruebas de integración. |
| `RESTExceptionMapper` | `catch (IOException)`, líneas 22-23 | Código defensivo. Solo se ejecutaría si Jackson no pudiera serializar `RESTExceptionSerializable`, que tiene dos campos (`Integer` y `String`) con sus getters, sin ciclos ni tipos especiales. El resto de ramas se prueban en `RESTExceptionMapperTest`. |
| `search.FindListener` | Los tres `catch (IndexOutOfBoundsException)` (líneas 42-43, 55-56 y 75-76) | ANTLR no lanza `IndexOutOfBoundsException` cuando a un nodo le faltan hijos: `RuleContext.getChild` devuelve `null` y lo que salta es una `NullPointerException`, que no se captura. Es el error [#67](https://github.com/luuizexe/plataforma_xestion_tecnica_VVS/issues/67); sus tres pruebas están desactivadas en `FindListenerTest`. |
| `search.FindListener` | La rama del `break` al encontrar `]` en `enterTestIn` (líneas 67-68) | La gramática (`L_SQUARE STRING (',' STRING)* R_SQUARE`) pone los valores en las posiciones impares y el `]` siempre en una posición par. El bucle solo recorre posiciones impares, así que nunca llega al `]`. |
| `ComponentResource` | La rama implícita del `switch` sin `default` en `modifyComponent` (línea 188) y en `modifyFieldComponent` (línea 293) | Es una rama que añade el compilador para el caso en que el valor no coincide con ningún `case`. Los cuatro valores de `FieldTypes` tienen su `case`, y un valor `null` lanza `NullPointerException` antes de entrar. |

Para no dejar en esta lista cosas que sí se podían probar, se añadieron dos pruebas a las clases comunes, que no pertenecen a ningún área:

- `RESTExceptionMapperTest`, que cubre las tres ramas del mapper.
- `DataLoaderIT`, que vuelve a ejecutar la carga inicial y comprueba que no duplica el usuario `root` ni las plantillas por defecto. Así se cubren las ramas que solo se dan en producción, donde la base de datos conserva los datos entre reinicios (`ddl-auto=update`). En las pruebas la base de datos se crea vacía en cada arranque.

### Código que solo recorren pruebas desactivadas

Estas líneas tienen pruebas escritas, pero están desactivadas porque el código tiene un error. Se cubrirán en cuanto se corrija el error y se quite el `@Disabled`.

| Clase | Qué falta | Pruebas desactivadas e issue |
|---|---|---|
| `AuthorizationManager` (90 % líneas, 82 % ramas) | La excepción de una petición sin token a una ruta protegida (línea 39) y la de un token desconocido (línea 57), con sus ramas en las líneas 38 y 42. En la línea 45, la rama de un usuario sin rol. | `testRequestWithoutToken`, `testRequestWithEmptyToken` y `testRequestWithUnknownToken` ([#5](https://github.com/luuizexe/plataforma_xestion_tecnica_VVS/issues/5), responde 404 en lugar de 401) y las pruebas `testNoRole*` ([#8](https://github.com/luuizexe/plataforma_xestion_tecnica_VVS/issues/8), `NullPointerException` con usuarios sin rol). |
| `TemplateResource` (72 % líneas, 64 % ramas) | `modifyFieldTemplate` (líneas 271-286) y `removeTemplateField` (líneas 315-334) enteros, y las ramas de `templateDoesntContainsField` (líneas 205 y 207). | Las pruebas de modificar y borrar un campo de `TemplateResourceTest` ([#21](https://github.com/luuizexe/plataforma_xestion_tecnica_VVS/issues/21) y [#22](https://github.com/luuizexe/plataforma_xestion_tecnica_VVS/issues/22)): la condición invertida de `templateDoesntContainsField` hace que se lance `TemplateFieldNotFoundException` aunque el campo exista. |
| `ComponentResource` | En `addComponent`, la rama de una plantilla nula (líneas 97 y 99). | Prueba de plantilla nula de `ComponentResourceTest` ([#2](https://github.com/luuizexe/plataforma_xestion_tecnica_VVS/issues/2), `NullPointerException` al construir el mensaje). |
| `ComponentResource` | En `modifyFieldComponent`, los `catch (EntityNotFoundException)` de `LINK` (líneas 310-311) y de `NUMBER` (líneas 318-319). Con el código actual no se pueden alcanzar: `getReferenceById` no comprueba que el componente exista y `new BigDecimal` lanza `NumberFormatException`. | Pruebas de enlace inexistente y de número mal formado de `ComponentResourceTest` ([#32](https://github.com/luuizexe/plataforma_xestion_tecnica_VVS/issues/32) y [#33](https://github.com/luuizexe/plataforma_xestion_tecnica_VVS/issues/33)). |
| `SearchResource` (91 % líneas, 100 % ramas) | Los tres `catch (IndexOutOfBoundsException)` de la paginación (líneas 95-96, 136-137 y 178-179). Solo se llega con un `skip` negativo, que `subList` rechaza. | `SearchResourceTest.testSearchTemplatesNegativeSkip` ([#70](https://github.com/luuizexe/plataforma_xestion_tecnica_VVS/issues/70)): con `skip` negativo se devuelve una lista vacía en lugar de un error o de empezar desde 0. Componentes y usuarios comparten el mismo código y el mismo error. |

En el resto de clases, las pruebas desactivadas no dejan líneas sin cubrir, porque el código que prueban se ejecuta también en otras pruebas: fallan por lo que comprueban sus asserts, no por no llegar a la línea.

### Clases pendientes de una prueba

Esto sí se puede cubrir y queda pendiente de una prueba en el área correspondiente. Cuando se añadan, hay que regenerar este documento.

**Componentes (Luis):**

| Clase | Qué falta |
|---|---|
| `ComponentResource` | En `modifyComponent`, el caso `NUMBER` del `switch` (líneas 207-212). En `removeComponentField`, el `catch (EntityNotFoundException)` (líneas 364-365). |
| `FieldDeserializer` | El `catch (IllegalArgumentException)` de contenido con formato incorrecto (líneas 83-84). |
| `FieldDeserializer.FieldDeserializerJacksonException` | Los getters `getLocation()` y `getProcessor()` (líneas 31 y 41), que solo llama Jackson al construir mensajes de error. |
| `Component`, `Field` (75 % ramas) | En `equals`, la rama en la que se compara con un objeto de otro tipo. |
| `ComponentExceptionTemplate` (50 % ramas) | El mensaje cuando el componente no tiene nombre (`name == null`). |

**Plantillas (Mario):**

| Clase | Qué falta |
|---|---|
| `TemplateResource` | En `getAllTemplates`, la rama de `skip` nulo con paginación (línea 104). En `addFieldTemplate`, un nombre de campo que ya existe pero en otra plantilla (línea 245). |
| `Template`, `TemplateField` (75 % ramas) | En `equals`, la rama en la que se compara con un objeto de otro tipo. |

## Cómo regenerar las cifras

```bash
cd pleste-server
mvn clean verify
```

Después hay que abrir `target/site/jacoco-merged/index.html`. Para las tablas de este documento se usó `target/site/jacoco-merged/jacoco.csv`.
