# Diagrama de estados de la plantilla

El ciclo de vida de una plantilla (`Template`) en `pleste-server` se gestiona principalmente desde `TemplateResource` (y su uso desde `ComponentResource`). Según si la plantilla existe en base de datos y si tiene componentes asociados o no, las operaciones sobre ella y sus campos producen distintos resultados.

```mermaid
stateDiagram-v2
    [*] --> NoExiste

    NoExiste: No existe
    NoExiste: (sin crear o eliminada)
    SinComponentes: Creada sin componentes
    SinComponentes: (borrable y editable)
    EnUso: En uso
    EnUso: (al menos 1 componente)

    NoExiste --> NoExiste: GET / DELETE / campo / 404
    NoExiste --> SinComponentes: addTemplate / 200

    SinComponentes --> SinComponentes: GET / PUT / gestión campos
    SinComponentes --> NoExiste: removeTemplate / 204
    SinComponentes --> EnUso: addComponent

    EnUso --> EnUso: GET / PUT / borrar o editar / 400
    EnUso --> SinComponentes: removeComponent (último)
```

Una plantilla puede tener múltiples campos (`TemplateField`) y múltiples componentes (`Component`) asociados. Mientras exista al menos un componente que la referencie, permanece en estado **En uso** y queda protegida frente a borrados o modificaciones estructurales de sus campos.

## Transiciones y pruebas

Las transiciones de estado sobre base de datos real se prueban en `TemplateLifecycleIT` (integración), y las respuestas con mocks para cada operación en `TemplateResourceTest` (unidad).

| Estado de origen | Evento | Estado de destino | Prueba (`TemplateLifecycleIT` / `TemplateResourceTest`) |
|---|---|---|---|
| No existe | Consultar o borrar plantilla inexistente (`getTemplate`, `removeTemplate`, `addFieldTemplate`) | No existe (`404 TemplateNotFoundException`) | `TemplateResourceTest.testGetTemplateNotFoundThrows`, `testRemoveTemplateNotFoundThrows`, `testAddFieldTemplateNotFoundThrows` |
| No existe | Crear plantilla (`addTemplate`) | Creada sin componentes | `TemplateLifecycleIT.testAddTemplateGeneratesPositiveId` |
| Creada sin componentes | Modificar plantilla (`modifyTemplate`) | Creada sin componentes | `TemplateLifecycleIT.testModifyTemplateUpdatesDescription` |
| Creada sin componentes | Añadir campo (`addFieldTemplate`) | Creada sin componentes | `TemplateLifecycleIT.testAddFieldToTemplateReturnsPositiveId`, `testAddFieldToTemplateIncreasesCount` |
| Creada sin componentes | Añadir campo con nombre duplicado (`addFieldTemplate`) | Creada sin componentes (`409 TemplateFieldAlreadyExistsException`) | `TemplateLifecycleIT.testAddDuplicateFieldNameThrows` |
| Creada sin componentes | Modificar o borrar campo (`modifyFieldTemplate`, `removeTemplateField`) | Creada sin componentes | `TemplateResourceTest.testModifyFieldTemplateSuccess`, `testRemoveTemplateFieldSuccess` |
| Creada sin componentes | Borrar plantilla (`removeTemplate`) | No existe | `TemplateLifecycleIT.testDeleteUnusedTemplateDeletesSuccessfully` |
| Creada sin componentes | Crear componente asociado (`addComponent`) | En uso | `TemplateLifecycleIT.testDeleteTemplateInUseThrows` |
| En uso | Intentar borrar plantilla (`removeTemplate`) | En uso (`400 TemplateStillInUseException`) | `TemplateLifecycleIT.testDeleteTemplateInUseThrows` |
| En uso | Intentar añadir campo (`addFieldTemplate`) | En uso (`400 TemplateStillInUseException`) | `TemplateLifecycleIT.testAddFieldToTemplateInUseThrows` |
| En uso | Eliminar el último componente asociado (`removeComponent`) | Creada sin componentes | `TemplateLifecycleIT.testTemplateBecomesDeletableAfterComponentRemoved` |

El diagrama refleja el comportamiento esperado según la especificación de `TemplateResource`. Existen pruebas desactivadas con `@Disabled` por errores detectados en el código original que aún no se han corregido:

- `TemplateLifecycleIT.testAddDuplicateFieldNameThrows`: `addFieldTemplate` no detecta nombres de campo duplicados en la misma plantilla debido a una consulta SQL nativa errónea (`':name'` entre comillas simples en `SQLTemplateFieldDao`).
- `TemplateResourceTest.testModifyFieldTemplateSuccess` y `testRemoveTemplateFieldSuccess`: lanzan `TemplateFieldNotFoundException` aunque el campo pertenezca a la plantilla por la condición invertida en `templateDoesntContainsField`.