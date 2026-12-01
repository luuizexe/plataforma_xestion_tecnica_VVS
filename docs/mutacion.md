# Pruebas de mutación (PIT)

## Configuración

PIT 1.17.0 está configurado en `pleste-server/pom.xml`, con `pitest-junit5-plugin` 1.2.1 y `junit-platform-launcher` para lanzar las pruebas de JUnit 5. No está ligado al ciclo de vida de Maven: hay que ejecutarlo a mano porque tarda varios minutos.

```bash
cd pleste-server
mvn test-compile org.pitest:pitest-maven:mutationCoverage
```

El informe queda en `target/pit-reports/index.html`, y el detalle de cada mutante en `target/pit-reports/mutations.csv`.

- **Clases mutadas:** todo `gal.udc.fic.prperez.pleste.service.*` excepto las clases que genera ANTLR (`Find*`) y `Application`, por los mismos motivos que en la cobertura ([cobertura.md](cobertura.md)).
- **Pruebas:** solo las unitarias (`*Test`). Las de integración (`*IT`) quedan fuera porque levantan Spring y el servidor HTTP para cada mutante, y el análisis pasaría de minutos a horas. Por eso el código que solo ejecutan las pruebas de integración aparece aquí como "sin cobertura".
- **Pruebas desactivadas:** PIT no ejecuta las pruebas marcadas con `@Disabled`, las que detectan errores todavía sin corregir. El código que solo recorren ellas aparece también como "sin cobertura".
- **Mutadores:** el conjunto por defecto de PIT. Incluye, entre otros:
  - Negar condiciones y cambiar los límites de las comparaciones.
  - Eliminar llamadas a métodos `void`.
  - Devolver `null`, vacío, `true`, `false` o `0` en lugar del valor real.

## Cómo leer los resultados

Para cada mutante (un pequeño cambio en el código), PIT ejecuta las pruebas que pasan por esa línea:

- **Muerto:** alguna prueba falla. Las pruebas detectan ese cambio.
- **Superviviente:** todas las pruebas siguen pasando. La línea se ejecuta, pero ningún assert comprueba su efecto.
- **Sin cobertura:** ninguna prueba ejecuta la línea.

Se usan dos indicadores:

- **Puntuación de mutación** = muertos / generados.
- **Fuerza de las pruebas** = muertos / (generados − sin cobertura). Mide lo buenas que son las pruebas que existen, sin penalizar el código sin probar, que ya se refleja en la cobertura.

## Resultados globales

Estado medido el 01/12/2026 sobre `main` en el commit `3b6c84d`, con todas las pruebas de las cuatro áreas: usuarios (Javi), componentes (Luis), plantillas (Mario) y búsqueda (Nico). El código de producción es el original, sin corregir los errores encontrados.

| Ejecución | Generados | Muertos | Supervivientes | Sin cobertura | Puntuación | Fuerza |
|---|---|---|---|---|---|---|
| Primera ejecución (26/10, con las correcciones y sin plantillas) | 415 | 200 | 72 | 143 | 48 % | 74 % |
| Tras añadir pruebas (26/10, con las correcciones y sin plantillas) | 415 | 222 | 51 | 142 | 53 % | 81 % |
| Código original, con plantillas y sin búsqueda (23/11) | 397 | 229 | 54 | 114 | 58 % | 81 % |
| Con las pruebas de búsqueda (01/12) | 397 | 345 | 22 | 30 | 86,9 % | 94,0 % |
| **Actual (01/12, con las pruebas nuevas de componentes y plantillas)** | **397** | **373** | **11** | **13** | **94,0 %** | **97,1 %** |

Las dos primeras filas se midieron cuando la rama todavía tenía las correcciones de usuarios y autenticación, que se han retirado. Por eso hay menos mutantes generados: el código de esas correcciones ya no existe.

Por área, en la ejecución actual:

| Área | Generados | Muertos | Supervivientes | Sin cobertura | Puntuación | Fuerza |
|---|---|---|---|---|---|---|
| Usuarios y autenticación (Javi) | 59 | 57 | 1 | 1 | **96,6 %** | **98,3 %** |
| Componentes (Luis) | 95 | 93 | 2 | 0 | **97,9 %** | **97,9 %** |
| Plantillas (Mario) | 68 | 57 | 2 | 9 | 83,8 % | **96,6 %** |
| Búsqueda (Nico) | 143 | 134 | 6 | 3 | 93,7 % | 95,7 % |
| Código común | 32 | 32 | 0 | 0 | 100 % | 100 % |

En todas las áreas, **los únicos supervivientes que quedan son mutantes equivalentes**, y lo que queda sin cobertura es código que solo recorren pruebas desactivadas por un error conocido. Se detalla en cada sección. El único mutante de código común que el 23/11 quedaba sin cobertura (`OpenApiResource.getOpenApi`) ahora lo mata `OpenApiResourceTest`.

## Usuarios, autenticación y código común

### Hallazgos y pruebas nuevas

En la primera ejecución sobrevivieron 22 mutantes en estas clases. Se añadieron pruebas para todos los que se podían matar:

| Clase | Antes | Después | Qué revelaba el mutante | Prueba añadida |
|---|---|---|---|---|
| `UsersResource` | 44/45 | 45/45 | Con `setUser` devolviendo `null`, ninguna prueba fallaba: no se comprobaba el valor devuelto. | `UsersResourceTest.testSetUserReturnsSavedUser` |
| `DataLoader` | 0/17 | 17/17 | Las pruebas de Spring ejecutaban la carga inicial al arrancar, pero ninguna comprobaba qué se cargaba. Se podían quitar las condiciones `if` o las llamadas a `setUsername`, `setPassword`, `setRole` o `getFields().add(...)` sin que nada fallara. | `DataLoaderTest` (con mocks): usuario `root` (nombre, email, contraseña y rol), las tres plantillas con su descripción y sus campos, y que no se cree nada si ya existe. |
| `SQLDaoFactoryUtil` | 4/6 | 6/6 | `getSqlTemplateFieldDao` y `getSqlUserDao` podían devolver `null`: ninguna prueba unitaria los usaba. | `SQLDaoFactoryUtilTest` |

Las cifras de `UsersResource` de esta tabla son de cuando tenía las correcciones. Con el código original, PIT genera 30 mutantes y las pruebas activas los matan todos. `DataLoader` (17/17), `SQLDaoFactoryUtil` (6/6), `User` (5/5) y `RESTExceptionMapper` (4/4) siguen igual.

### Mutantes que quedan y su justificación

| Clase | Mutante | Estado | Justificación |
|---|---|---|---|
| `Token.hashCode` (línea 60) | Devolver `0` en lugar de `Objects.hashCode(id)` | Superviviente | **Mutante equivalente para cualquier prueba de comportamiento.** Con una constante como `0` se sigue cumpliendo el contrato con `equals`: dos tokens iguales tienen el mismo hash. El contrato no obliga a que dos tokens distintos tengan hashes distintos, así que una prueba que lo exigiera estaría probando la implementación y no el comportamiento. |
| `AuthorizationManager.filter` (línea 39) | Negar `token == null` al construir el mensaje de error | Sin cobertura | Es la excepción de una petición sin token a una ruta protegida. Solo la ejecutan `testRequestWithoutToken` y `testRequestWithEmptyToken`, desactivadas porque el código responde 404 en lugar de 401. Se cubrirá al corregir el error y reactivarlas. |

## Componentes y plantillas

### Hallazgos y pruebas nuevas

En la ejecución con las pruebas de búsqueda, componentes tenía 10 supervivientes y 13 sin cobertura, y plantillas 5 supervivientes y 13 sin cobertura. Cada uno señalaba algo que las pruebas no comprobaban, y se añadieron pruebas para todos los que se podían matar:

| Clase y línea | Mutante | Qué revelaba | Estado ahora |
|---|---|---|---|
| `ComponentResource.addComponent` (99) | Negar `getTemplate() == null` al construir el mensaje | No se comprobaba el id de la plantilla en el mensaje de `TemplateNotFoundException`. | Muerto |
| `ComponentResource.addComponent` (120) | Negar `isFieldMissing(field)` | No se comprobaba qué campos obligatorios aparecen en el mensaje de `ComponentFieldIsMandatoryException`. | Muerto |
| `ComponentResource.getComponent` (167) | Eliminar `setTemplate(new Template(id))` | No se comprobaba que la plantilla del componente devuelto solo lleve el id. | Muerto |
| `ComponentResource.getFieldsComponent` (268) | Devolver `null` en la conversión de cada campo | Solo se comprobaba el tamaño de la lista devuelta, no su contenido. | Muerto |
| `ComponentResource.modifyComponent` (185-209) | Eliminar `setDescription` o los `setContent`, y forzar el resultado del filtro de campos | No se comprobaba que la modificación guardara la descripción y el contenido de cada tipo de campo. Los casos `DATETIME`, `LINK` y `NUMBER` ni se ejecutaban. | Muertos |
| `ComponentExceptionTemplate` (9) | Negar `name != null` | No se comprobaba el mensaje cuando el componente no tiene nombre. | Muerto |
| `Component.equals`, `Field.equals`, `Template.equals`, `TemplateField.equals` | Devolver `true` | Ninguna prueba comparaba con un objeto de otro tipo. | Muertos |
| `FieldDeserializerJacksonException` (31 y 41) | Devolver `null` en `getLocation()` y `getProcessor()` | Ninguna prueba unitaria llamaba a esos getters. | Muertos |
| `TemplateResource.getAllTemplates` (104) | Negar `skip == null` | La prueba usaba `skip = 0`, que da el mismo resultado con y sin el mutante. | Muerto |
| `TemplateResource.getTemplateComponents` (195) | Eliminar `setTemplate(new Template(id))` | No se comprobaba que la plantilla de cada componente devuelto solo lleve el id. | Muerto |
| `TemplateResource.templateDoesntContainsField` (207) | Que `anyMatch` devuelva siempre `true` | No se probaba un campo que pertenece a otra plantilla. | Muerto |

### Mutantes que quedan y su justificación

| Clase y línea | Mutante | Estado | Justificación |
|---|---|---|---|
| `Component.hashCode` (86), `Field.hashCode` (75), `Template.hashCode` (73), `TemplateField.hashCode` (70) | Devolver `0` | Superviviente | Mutantes equivalentes por el mismo motivo que `Token.hashCode`: una constante sigue cumpliendo el contrato con `equals`. |
| `TemplateResource.modifyFieldTemplate` (273, 277 y 278) y `removeTemplateField` (317, 322, 324, 328 y 330) | Negar condiciones, eliminar llamadas y forzar el resultado del filtro | Sin cobertura (9) | Es el código que va después de comprobar que el campo existe. Solo lo ejecutan las pruebas de modificar y borrar un campo existente, desactivadas por la condición invertida de `templateDoesntContainsField` ([#21](https://github.com/luuizexe/plataforma_xestion_tecnica_VVS/issues/21) y [#22](https://github.com/luuizexe/plataforma_xestion_tecnica_VVS/issues/22)). |

## Búsqueda

**Búsqueda (Nico): 6 supervivientes y 3 sin cobertura.**

Con las pruebas de búsqueda integradas, el área pasa de 19 a 134 mutantes muertos. Los 38 supervivientes de la ejecución del 23/11 (`FindListener`, `TestIn`, `TestString`, `TestNumber.Operator`, los nodos `AndNode`/`OrNode`/`RootNode`/`Node` y `JSONDatetime`) ya están todos muertos, y `EntityFactory` y `TestNumber` tienen todos sus mutantes cubiertos. Lo que queda está en la paginación de `SearchResource`, que es igual en `searchTemplates`, `searchComponents` y `searchUsers`:

| Clase y línea | Mutante | Estado | Justificación |
|---|---|---|---|
| `SearchResource` (85, 126 y 168) | Cambiar `to > result.size()` por `to >= result.size()` | Superviviente | **Mutante equivalente.** Cuando `to` es igual al tamaño, el código mutado ejecuta `to = result.size()`, que deja `to` con el mismo valor. No hay entrada que dé un resultado distinto. |
| `SearchResource` (89, 130 y 172) | Cambiar `from > to` por `from >= to` | Superviviente | **Mutante equivalente.** Cuando `from` es igual a `to`, el código mutado ejecuta `from = to`, que tampoco cambia nada. |
| `SearchResource` (96, 137 y 179) | Devolver `null` en lugar de la lista vacía del `catch (IndexOutOfBoundsException)` | Sin cobertura | Solo se llega con un `skip` negativo. La prueba que lo usa (`SearchResourceTest.testSearchTemplatesNegativeSkip`) está desactivada por el error [#70](https://github.com/luuizexe/plataforma_xestion_tecnica_VVS/issues/70): se devuelve una lista vacía en lugar de un error o de empezar desde 0. |

## Conclusión

- **Todos los supervivientes que quedan en el proyecto son mutantes equivalentes** (los cinco `hashCode` y las seis comparaciones de límites de la paginación de `SearchResource`), y los 13 sin cobertura están en código que solo recorren pruebas desactivadas por un error con su issue (#5, #21, #22 y #70).
- PIT encontró cosas que la cobertura no mostraba. `DataLoader` aparecía al 100 % de líneas en JaCoCo, pero ninguna prueba unitaria comprobaba lo que hacía (0 de 17 mutantes muertos); ahora está a 17/17. En componentes y plantillas, varias líneas cubiertas no tenían ningún assert sobre su efecto (los mensajes de las excepciones, el contenido de las listas devueltas, la descripción al modificar), y se añadieron las pruebas que faltaban.
- Desde la primera ejecución, el proyecto pasa del 48 % al 94,0 % de puntuación y del 74 % al 97,1 % de fuerza.
