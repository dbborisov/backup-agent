alter table pipeline_step rename column step_order to ord;
alter table pipeline_step rename column config_json to params_json;

alter table run add column trigger_type varchar(16) default 'MANUAL';
alter table run add column correlation_id varchar(64);
alter table run add column error_summary clob;

alter table run_log add column step_ord int;
alter table run_log add column stacktrace clob;

alter table artifacts add column kind varchar(20);

alter table processed_remote add column conn_ref varchar(120);
alter table processed_remote add column sha256 varchar(96);
alter table processed_remote add column run_id bigint;
alter table processed_remote add constraint fk_processed_run foreign key (run_id) references run(id);

create index if not exists idx_processed_conn on processed_remote(conn_ref);
