-- Swagger AI Agent: authoritative capability registry, audit and conversational memory.

create table service_source (
    id               varchar(63)  primary key,
    display_name     varchar(120) not null,
    base_url         varchar(500) not null,
    spec_path        varchar(200) not null,
    domain           varchar(63)  not null,
    credential_mode  varchar(32)  not null,
    enabled          boolean      not null,
    created_at       timestamptz  not null,
    updated_at       timestamptz  not null
);

create table ingestion_run (
    id            uuid         primary key,
    service_id    varchar(63)  not null references service_source (id),
    triggered_by  varchar(200) not null,
    status        varchar(16)  not null check (status in ('SUCCEEDED', 'UNCHANGED', 'FAILED')),
    started_at    timestamptz  not null,
    finished_at   timestamptz  not null,
    spec_hash     char(64),
    diff          jsonb,
    warnings      jsonb        not null default '[]',
    error         text
);
create index ingestion_run_service_started_idx on ingestion_run (service_id, started_at desc);

create table capability (
    id                varchar(200) primary key,
    service_id        varchar(63)  not null references service_source (id),
    operation_id      varchar(128) not null,
    domain            varchar(63)  not null,
    lifecycle         varchar(16)  not null check (lifecycle in ('ACTIVE', 'DEPRECATED', 'REMOVED')),
    current_version   integer      not null check (current_version >= 1),
    approved_version  integer,
    rejected_version  integer,
    risk_level        smallint     not null check (risk_level between 1 and 4),
    summary           text         not null,
    description       text         not null,
    tags              jsonb        not null default '[]',
    method            varchar(10)  not null,
    path              varchar(1000) not null,
    contract_hash     char(64)     not null,
    semantic_hash     char(64)     not null,
    created_at        timestamptz  not null,
    updated_at        timestamptz  not null,
    row_version       bigint       not null default 0,
    unique (service_id, operation_id),
    check (approved_version is null or approved_version <= current_version),
    check (rejected_version is null or rejected_version <= current_version)
);
create index capability_service_idx on capability (service_id);
create index capability_updated_idx on capability (updated_at desc);

create table capability_version (
    capability_id  varchar(200) not null references capability (id),
    version        integer      not null,
    contract_hash  char(64)     not null,
    contract       jsonb        not null,
    created_at     timestamptz  not null,
    primary key (capability_id, version)
);

create table approval_decision (
    id             uuid         primary key,
    capability_id  varchar(200) not null,
    version        integer      not null,
    decision       varchar(16)  not null check (decision in ('APPROVE', 'REJECT')),
    decided_by     varchar(200) not null,
    reason         text,
    decided_at     timestamptz  not null,
    foreign key (capability_id, version) references capability_version (capability_id, version)
);

create table index_outbox (
    id             bigserial    primary key,
    capability_id  varchar(200) not null references capability (id),
    created_at     timestamptz  not null,
    attempts       integer      not null default 0,
    last_error     text,
    processed_at   timestamptz
);
create index index_outbox_pending_idx on index_outbox (id) where processed_at is null;

create table audit_event (
    id                  uuid         primary key,
    occurred_at         timestamptz  not null,
    event_type          varchar(64)  not null,
    actor               varchar(200) not null,
    tenant              varchar(100),
    correlation_id      varchar(64),
    capability_id       varchar(200),
    capability_version  integer,
    outcome             varchar(32)  not null,
    detail              jsonb        not null default '{}'
);
create index audit_event_occurred_idx on audit_event (occurred_at desc);
create index audit_event_correlation_idx on audit_event (correlation_id);
create index audit_event_capability_idx on audit_event (capability_id, occurred_at desc);

create table conversation (
    id          uuid         primary key,
    owner       varchar(200) not null,
    tenant      varchar(100) not null,
    title       varchar(120) not null,
    created_at  timestamptz  not null,
    updated_at  timestamptz  not null
);
create index conversation_owner_idx on conversation (owner, tenant, updated_at desc);

create table conversation_message (
    id               bigserial    primary key,
    conversation_id  uuid         not null references conversation (id),
    role             varchar(16)  not null check (role in ('user', 'assistant')),
    content          text         not null,
    status           varchar(32),
    evidence         jsonb        not null default '[]',
    created_at       timestamptz  not null
);
create index conversation_message_conversation_idx on conversation_message (conversation_id, id);
