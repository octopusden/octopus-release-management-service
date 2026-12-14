# Модель данных

## ER-диаграмма

```mermaid
erDiagram
    COMPONENT ||--o{ BUILD : "component_id"
    BUILD ||--o| E2E_STATUS : "build_id"

    COMPONENT {
        bigint ID PK
        varchar NAME
    }
    BUILD {
        bigint ID PK
        bigint COMPONENT_ID FK
        varchar VERSION
    }
    E2E_STATUS {
        bigint ID PK
        bigint BUILD_ID FK "unique"
        boolean STATUS "default false"
    }
}
```

## Таблицы

### COMPONENT

| Колонка | Тип | Ограничения | Описание |
|---|---|---|---|
| `ID` | `BIGINT` | `PRIMARY KEY` | Идентификатор компонента |
| `NAME` | `VARCHAR(255)` | `NOT NULL` | Имя компонента |

### BUILD

| Колонка | Тип | Ограничения | Описание |
|---|---|---|---|
| `ID` | `BIGINT` | `PRIMARY KEY` | Идентификатор сборки |
| `COMPONENT_ID` | `BIGINT` | `NOT NULL`, `REFERENCES COMPONENT(ID)` | Принадлежность к компоненту |
| `VERSION` | `VARCHAR(255)` | `NOT NULL` | Версия сборки |

### E2E_STATUS

| Колонка | Тип | Ограничения | Описание |
|---|---|---|---|
| `ID` | `BIGINT` | `PRIMARY KEY` | Идентификатор записи статуса |
| `BUILD_ID` | `BIGINT` | `NOT NULL`, `UNIQUE`, `REFERENCES BUILD(ID)` | Ссылка на сборку (1:1) |
| `STATUS` | `BOOLEAN` | `NOT NULL`, `DEFAULT FALSE` | Признак прохождения E2E-проверки |

## Связи

- `COMPONENT 1 ─── N BUILD` — у компонента много сборок.
- `BUILD 1 ─── 0..1 E2E_STATUS` — у каждой сборки не более одной записи статуса E2E (`BUILD_ID` уникален).

## DDL (PostgreSQL)

```sql
CREATE TABLE COMPONENT (
    ID   BIGINT PRIMARY KEY,
    NAME VARCHAR(255) NOT NULL
);

CREATE TABLE BUILD (
    ID            BIGINT PRIMARY KEY,
    COMPONENT_ID  BIGINT NOT NULL REFERENCES COMPONENT(ID),
    VERSION       VARCHAR(255) NOT NULL
);

CREATE TABLE E2E_STATUS (
    ID       BIGINT PRIMARY KEY,
    BUILD_ID BIGINT NOT NULL UNIQUE REFERENCES BUILD(ID),
    STATUS   BOOLEAN NOT NULL DEFAULT FALSE
);
```

## Примечания

- `ID` всех таблиц — внешний, присваивается источником данных (не генерируется локально).
- `E2E_STATUS.STATUS` по умолчанию `FALSE`; выставляется в `TRUE` после прохождения E2E-проверки.
- Связь `BUILD ↔ E2E_STATUS` — 1:1, обеспечивается `UNIQUE` на `BUILD_ID`.
- При повторной загрузке сборок использовать upsert: `ON CONFLICT (ID) DO UPDATE` для `COMPONENT` и `BUILD`, `ON CONFLICT (BUILD_ID) DO NOTHING` для `E2E_STATUS` (чтобы не сбрасывать уже выставленный `STATUS`).
