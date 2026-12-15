-- DROP SCHEMA public;

CREATE SCHEMA public AUTHORIZATION pg_database_owner;

COMMENT ON SCHEMA public IS 'standard public schema';

-- DROP TYPE public."actor_catalog_type";

CREATE TYPE public."actor_catalog_type" AS ENUM (
	'source_catalog',
	'destination_catalog');

-- DROP TYPE public."actor_type";

CREATE TYPE public."actor_type" AS ENUM (
	'source',
	'destination');

-- DROP TYPE public."attempt_status";

CREATE TYPE public."attempt_status" AS ENUM (
	'running',
	'failed',
	'succeeded');

-- DROP TYPE public."auth_provider";

CREATE TYPE public."auth_provider" AS ENUM (
	'airbyte',
	'google_identity_platform',
	'keycloak');

-- DROP TYPE public."auto_propagation_status";

CREATE TYPE public."auto_propagation_status" AS ENUM (
	'disable',
	'ignore',
	'propagate_columns',
	'propagate_fully');

-- DROP TYPE public."backfill_preference";

CREATE TYPE public."backfill_preference" AS ENUM (
	'enabled',
	'disabled');

-- DROP TYPE public."config_origin_type";

CREATE TYPE public."config_origin_type" AS ENUM (
	'user',
	'breaking_change',
	'connector_rollout');

-- DROP TYPE public."config_resource_type";

CREATE TYPE public."config_resource_type" AS ENUM (
	'actor_definition',
	'user',
	'workspace',
	'connection',
	'source',
	'destination');

-- DROP TYPE public."config_scope_type";

CREATE TYPE public."config_scope_type" AS ENUM (
	'organization',
	'workspace',
	'actor');

-- DROP TYPE public."connector_rollout_state_category";

CREATE TYPE public."connector_rollout_state_category" AS ENUM (
	'active',
	'terminal');

-- DROP TYPE public."connector_rollout_state_type";

CREATE TYPE public."connector_rollout_state_type" AS ENUM (
	'initialized',
	'in_progress',
	'paused',
	'finalizing',
	'succeeded',
	'errored',
	'failed_rolled_back',
	'canceled',
	'workflow_started');

-- DROP TYPE public."connector_rollout_strategy_type";

CREATE TYPE public."connector_rollout_strategy_type" AS ENUM (
	'manual',
	'automated',
	'overridden');

-- DROP TYPE public."geography_type";

CREATE TYPE public."geography_type" AS ENUM (
	'AUTO',
	'US',
	'EU');

-- DROP TYPE public."invitation_status";

CREATE TYPE public."invitation_status" AS ENUM (
	'pending',
	'accepted',
	'cancelled',
	'declined',
	'expired');

-- DROP TYPE public."job_config_type";

CREATE TYPE public."job_config_type" AS ENUM (
	'check_connection_source',
	'check_connection_destination',
	'discover_schema',
	'get_spec',
	'sync',
	'reset_connection',
	'refresh');

-- DROP TYPE public."job_status";

CREATE TYPE public."job_status" AS ENUM (
	'pending',
	'running',
	'incomplete',
	'failed',
	'succeeded',
	'cancelled');

-- DROP TYPE public."job_stream_status_incomplete_run_cause";

CREATE TYPE public."job_stream_status_incomplete_run_cause" AS ENUM (
	'failed',
	'canceled');

-- DROP TYPE public."job_stream_status_job_type";

CREATE TYPE public."job_stream_status_job_type" AS ENUM (
	'sync',
	'reset');

-- DROP TYPE public."job_stream_status_run_state";

CREATE TYPE public."job_stream_status_run_state" AS ENUM (
	'pending',
	'running',
	'complete',
	'incomplete',
	'rate_limited');

-- DROP TYPE public."namespace_definition_type";

CREATE TYPE public."namespace_definition_type" AS ENUM (
	'source',
	'destination',
	'customformat');

-- DROP TYPE public."non_breaking_change_preference_type";

CREATE TYPE public."non_breaking_change_preference_type" AS ENUM (
	'ignore',
	'disable',
	'propagate_columns',
	'propagate_fully');

-- DROP TYPE public."notification_type";

CREATE TYPE public."notification_type" AS ENUM (
	'webhook',
	'email');

-- DROP TYPE public."operator_type";

CREATE TYPE public."operator_type" AS ENUM (
	'normalization',
	'dbt',
	'webhook');

-- DROP TYPE public."orchestration_run_status";

CREATE TYPE public."orchestration_run_status" AS ENUM (
	'pending',
	'running',
	'failed',
	'succeeded',
	'cancelled');

-- DROP TYPE public."orchestration_task_run_status";

CREATE TYPE public."orchestration_task_run_status" AS ENUM (
	'pending',
	'running',
	'incomplete',
	'failed',
	'succeeded',
	'cancelled');

-- DROP TYPE public."orchestration_task_type";

CREATE TYPE public."orchestration_task_type" AS ENUM (
	'sync');

-- DROP TYPE public."payment_status";

CREATE TYPE public."payment_status" AS ENUM (
	'uninitialized',
	'okay',
	'grace_period',
	'disabled',
	'locked',
	'manual');

-- DROP TYPE public."permission_type";

CREATE TYPE public."permission_type" AS ENUM (
	'instance_admin',
	'organization_admin',
	'organization_editor',
	'organization_reader',
	'workspace_admin',
	'workspace_editor',
	'workspace_reader',
	'organization_member',
	'organization_runner',
	'workspace_runner',
	'dataplane');

-- DROP TYPE public."refresh_type";

CREATE TYPE public."refresh_type" AS ENUM (
	'MERGE',
	'TRUNCATE');

-- DROP TYPE public."release_stage";

CREATE TYPE public."release_stage" AS ENUM (
	'alpha',
	'beta',
	'generally_available',
	'custom');

-- DROP TYPE public."schedule_type";

CREATE TYPE public."schedule_type" AS ENUM (
	'manual',
	'basic_schedule',
	'cron');

-- DROP TYPE public."scope_type";

CREATE TYPE public."scope_type" AS ENUM (
	'workspace',
	'organization');

-- DROP TYPE public."secret_persistence_scope_type";

CREATE TYPE public."secret_persistence_scope_type" AS ENUM (
	'workspace',
	'organization');

-- DROP TYPE public."secret_persistence_type";

CREATE TYPE public."secret_persistence_type" AS ENUM (
	'google',
	'aws',
	'vault',
	'testing');

-- DROP TYPE public."secret_reference_scope_type";

CREATE TYPE public."secret_reference_scope_type" AS ENUM (
	'actor',
	'secret_storage',
	'connection_template',
	'actor_oauth_parameter');

-- DROP TYPE public."secret_storage_scope_type";

CREATE TYPE public."secret_storage_scope_type" AS ENUM (
	'workspace',
	'organization');

-- DROP TYPE public."secret_storage_type";

CREATE TYPE public."secret_storage_type" AS ENUM (
	'aws_secrets_manager',
	'google_secret_manager',
	'azure_key_vault',
	'vault',
	'local_testing');

-- DROP TYPE public."source_type";

CREATE TYPE public."source_type" AS ENUM (
	'api',
	'file',
	'database',
	'custom');

-- DROP TYPE public."state_type";

CREATE TYPE public."state_type" AS ENUM (
	'GLOBAL',
	'STREAM',
	'LEGACY');

-- DROP TYPE public."status";

CREATE TYPE public."status" AS ENUM (
	'invited',
	'registered',
	'disabled');

-- DROP TYPE public."status_type";

CREATE TYPE public."status_type" AS ENUM (
	'active',
	'inactive',
	'deprecated');

-- DROP TYPE public."subscription_status";

CREATE TYPE public."subscription_status" AS ENUM (
	'pre_subscription',
	'unsubscribed',
	'subscribed');

-- DROP TYPE public."support_level";

CREATE TYPE public."support_level" AS ENUM (
	'community',
	'certified',
	'none',
	'archived');

-- DROP TYPE public."support_state";

CREATE TYPE public."support_state" AS ENUM (
	'supported',
	'deprecated',
	'unsupported');

-- DROP TYPE public."usage_category_override";

CREATE TYPE public."usage_category_override" AS ENUM (
	'free',
	'internal');

-- DROP TYPE public."workload_status";

CREATE TYPE public."workload_status" AS ENUM (
	'claimed',
	'running',
	'pending',
	'success',
	'failure',
	'cancelled',
	'launched');

-- DROP TYPE public."workload_type";

CREATE TYPE public."workload_type" AS ENUM (
	'sync',
	'check',
	'discover',
	'spec');

-- DROP SEQUENCE public.airbyte_configs_id_seq;

CREATE SEQUENCE public.airbyte_configs_id_seq
	INCREMENT BY 1
	MINVALUE 1
	MAXVALUE 9223372036854775807
	START 1
	CACHE 1
	NO CYCLE;
-- DROP SEQUENCE public.attempts_id_seq;

CREATE SEQUENCE public.attempts_id_seq
	INCREMENT BY 1
	MINVALUE 1
	MAXVALUE 9223372036854775807
	START 1
	CACHE 1
	NO CYCLE;
-- DROP SEQUENCE public.jobs_id_seq;

CREATE SEQUENCE public.jobs_id_seq
	INCREMENT BY 1
	MINVALUE 1
	MAXVALUE 9223372036854775807
	START 1
	CACHE 1
	NO CYCLE;-- public.actor_catalog definition

-- Drop table

-- DROP TABLE public.actor_catalog;

CREATE TABLE public.actor_catalog (
	id uuid NOT NULL,
	"catalog" jsonb NOT NULL,
	catalog_hash varchar(32) NOT NULL,
	created_at timestamptz NOT NULL,
	modified_at timestamptz DEFAULT CURRENT_TIMESTAMP NOT NULL,
	catalog_type public."actor_catalog_type" NOT NULL,
	CONSTRAINT actor_catalog_pkey PRIMARY KEY (id)
);
CREATE INDEX actor_catalog_catalog_hash_id_idx ON public.actor_catalog USING btree (catalog_hash);


-- public.actor_oauth_parameter definition

-- Drop table

-- DROP TABLE public.actor_oauth_parameter;

CREATE TABLE public.actor_oauth_parameter (
	id uuid NOT NULL,
	workspace_id uuid NULL,
	actor_definition_id uuid NOT NULL,
	"configuration" jsonb NOT NULL,
	"actor_type" public."actor_type" NOT NULL,
	created_at timestamptz DEFAULT CURRENT_TIMESTAMP NOT NULL,
	updated_at timestamptz DEFAULT CURRENT_TIMESTAMP NOT NULL,
	organization_id uuid NULL,
	CONSTRAINT actor_oauth_parameter_pkey PRIMARY KEY (id),
	CONSTRAINT only_workspace_or_org_is_set CHECK (((organization_id IS NULL) OR (workspace_id IS NULL)))
);
CREATE INDEX actor_oauth_parameter_workspace_definition_idx ON public.actor_oauth_parameter USING btree (workspace_id, actor_definition_id);


-- public.airbyte_configs definition

-- Drop table

-- DROP TABLE public.airbyte_configs;

CREATE TABLE public.airbyte_configs (
	id int8 GENERATED BY DEFAULT AS IDENTITY( INCREMENT BY 1 MINVALUE 1 MAXVALUE 9223372036854775807 START 1 CACHE 1 NO CYCLE) NOT NULL,
	config_id varchar(36) NOT NULL,
	config_type varchar(60) NOT NULL,
	config_blob jsonb NOT NULL,
	created_at timestamptz DEFAULT CURRENT_TIMESTAMP NOT NULL,
	updated_at timestamptz DEFAULT CURRENT_TIMESTAMP NOT NULL,
	CONSTRAINT airbyte_configs_pkey PRIMARY KEY (id)
);
CREATE INDEX airbyte_configs_id_idx ON public.airbyte_configs USING btree (config_id);
CREATE UNIQUE INDEX airbyte_configs_type_id_idx ON public.airbyte_configs USING btree (config_type, config_id);


-- public.airbyte_configs_migrations definition

-- Drop table

-- DROP TABLE public.airbyte_configs_migrations;

CREATE TABLE public.airbyte_configs_migrations (
	installed_rank int4 NOT NULL,
	"version" varchar(50) NULL,
	description varchar(200) NOT NULL,
	"type" varchar(20) NOT NULL,
	script varchar(1000) NOT NULL,
	checksum int4 NULL,
	installed_by varchar(100) NOT NULL,
	installed_on timestamp DEFAULT now() NOT NULL,
	execution_time int4 NOT NULL,
	success bool NOT NULL,
	CONSTRAINT airbyte_configs_migrations_pk PRIMARY KEY (installed_rank)
);
CREATE INDEX airbyte_configs_migrations_s_idx ON public.airbyte_configs_migrations USING btree (success);


-- public.airbyte_jobs_migrations definition

-- Drop table

-- DROP TABLE public.airbyte_jobs_migrations;

CREATE TABLE public.airbyte_jobs_migrations (
	installed_rank int4 NOT NULL,
	"version" varchar(50) NULL,
	description varchar(200) NOT NULL,
	"type" varchar(20) NOT NULL,
	script varchar(1000) NOT NULL,
	checksum int4 NULL,
	installed_by varchar(100) NOT NULL,
	installed_on timestamp DEFAULT now() NOT NULL,
	execution_time int4 NOT NULL,
	success bool NOT NULL,
	CONSTRAINT airbyte_jobs_migrations_pk PRIMARY KEY (installed_rank)
);
CREATE INDEX airbyte_jobs_migrations_s_idx ON public.airbyte_jobs_migrations USING btree (success);


-- public.airbyte_metadata definition

-- Drop table

-- DROP TABLE public.airbyte_metadata;

CREATE TABLE public.airbyte_metadata (
	"key" varchar(255) NOT NULL,
	value varchar(255) NULL,
	CONSTRAINT airbyte_metadata_pkey PRIMARY KEY (key)
);


-- public.application definition

-- Drop table

-- DROP TABLE public.application;

CREATE TABLE public.application (
	id uuid NOT NULL,
	auth_user_id text NOT NULL,
	"name" varchar NOT NULL,
	client_id varchar NOT NULL,
	client_secret varchar NOT NULL,
	created_at timestamptz DEFAULT CURRENT_TIMESTAMP NOT NULL
);


-- public.attempts definition

-- Drop table

-- DROP TABLE public.attempts;

CREATE TABLE public.attempts (
	id int8 GENERATED BY DEFAULT AS IDENTITY( INCREMENT BY 1 MINVALUE 1 MAXVALUE 9223372036854775807 START 1 CACHE 1 NO CYCLE) NOT NULL,
	job_id int8 NULL,
	attempt_number int4 NULL,
	log_path varchar(255) NULL,
	"output" jsonb NULL,
	"status" public."attempt_status" NULL,
	created_at timestamptz NULL,
	updated_at timestamptz NULL,
	ended_at timestamptz NULL,
	failure_summary jsonb NULL,
	processing_task_queue varchar(255) NULL,
	attempt_sync_config jsonb NULL,
	CONSTRAINT attempts_pkey PRIMARY KEY (id)
);
CREATE INDEX attempts_status_idx ON public.attempts USING btree (status);
CREATE UNIQUE INDEX job_attempt_idx ON public.attempts USING btree (job_id, attempt_number);


-- public.auth_refresh_token definition

-- Drop table

-- DROP TABLE public.auth_refresh_token;

CREATE TABLE public.auth_refresh_token (
	value varchar NOT NULL,
	session_id varchar NOT NULL,
	revoked bool DEFAULT true NOT NULL,
	created_at timestamptz DEFAULT CURRENT_TIMESTAMP NOT NULL,
	updated_at timestamptz DEFAULT CURRENT_TIMESTAMP NOT NULL,
	CONSTRAINT auth_refresh_token_pkey PRIMARY KEY (value),
	CONSTRAINT auth_refresh_token_session_id_value_key UNIQUE (session_id, value)
);


-- public.declarative_manifest definition

-- Drop table

-- DROP TABLE public.declarative_manifest;

CREATE TABLE public.declarative_manifest (
	actor_definition_id uuid NOT NULL,
	description varchar(256) NOT NULL,
	manifest jsonb NOT NULL,
	spec jsonb NOT NULL,
	"version" int8 NOT NULL,
	created_at timestamptz DEFAULT CURRENT_TIMESTAMP NOT NULL,
	components_file_content text NULL,
	CONSTRAINT declarative_manifest_pkey PRIMARY KEY (actor_definition_id, version)
);


-- public.declarative_manifest_image_version definition

-- Drop table

-- DROP TABLE public.declarative_manifest_image_version;

CREATE TABLE public.declarative_manifest_image_version (
	major_version int4 NOT NULL,
	image_version varchar(256) NOT NULL,
	created_at timestamptz DEFAULT CURRENT_TIMESTAMP NOT NULL,
	updated_at timestamptz DEFAULT CURRENT_TIMESTAMP NOT NULL,
	image_sha varchar(256) NOT NULL,
	CONSTRAINT declarative_manifest_image_version_pkey PRIMARY KEY (major_version)
);


-- public.jobs definition

-- Drop table

-- DROP TABLE public.jobs;

CREATE TABLE public.jobs (
	id int8 GENERATED BY DEFAULT AS IDENTITY( INCREMENT BY 1 MINVALUE 1 MAXVALUE 9223372036854775807 START 1 CACHE 1 NO CYCLE) NOT NULL,
	config_type public."job_config_type" NULL,
	"scope" varchar(255) NULL,
	config jsonb NULL,
	"status" public."job_status" NULL,
	started_at timestamptz NULL,
	created_at timestamptz NULL,
	updated_at timestamptz NULL,
	metadata jsonb NULL,
	is_scheduled bool DEFAULT true NULL,
	CONSTRAINT jobs_pkey PRIMARY KEY (id)
);
CREATE INDEX jobs_config_scope_created_at_idx ON public.jobs USING btree (config_type, scope, created_at DESC) INCLUDE (status);
CREATE INDEX jobs_config_type_idx ON public.jobs USING btree (config_type);
CREATE INDEX jobs_scope_idx ON public.jobs USING btree (scope);
CREATE INDEX jobs_status_config_scope_idx ON public.jobs USING btree (status, config_type, scope);
CREATE INDEX jobs_status_idx ON public.jobs USING btree (status);
CREATE INDEX jobs_updated_at_idx ON public.jobs USING btree (updated_at);
CREATE INDEX scope_created_at_covering_idx ON public.jobs USING btree (scope, created_at DESC) INCLUDE (status, config_type);
CREATE INDEX scope_created_at_idx ON public.jobs USING btree (scope, created_at DESC);
CREATE INDEX scope_non_terminal_status_idx ON public.jobs USING btree (scope, status) WHERE (status <> ALL (ARRAY['failed'::job_status, 'succeeded'::job_status, 'cancelled'::job_status]));
CREATE INDEX scope_updated_at_idx ON public.jobs USING btree (scope, updated_at DESC);


-- public.oauth_state definition

-- Drop table

-- DROP TABLE public.oauth_state;

CREATE TABLE public.oauth_state (
	id varchar NOT NULL,
	state varchar NOT NULL,
	created_at timestamptz DEFAULT CURRENT_TIMESTAMP NOT NULL,
	updated_at timestamptz DEFAULT CURRENT_TIMESTAMP NOT NULL,
	CONSTRAINT oauth_state_pkey PRIMARY KEY (id)
);


-- public.observability_jobs_stats definition

-- Drop table

-- DROP TABLE public.observability_jobs_stats;

CREATE TABLE public.observability_jobs_stats (
	job_id int8 NOT NULL,
	connection_id uuid NOT NULL,
	workspace_id uuid NOT NULL,
	organization_id uuid NOT NULL,
	source_id uuid NOT NULL,
	source_definition_id uuid NOT NULL,
	source_image_tag varchar NULL,
	destination_id uuid NOT NULL,
	destination_definition_id uuid NOT NULL,
	destination_image_tag varchar NULL,
	created_at timestamptz NOT NULL,
	job_type varchar NULL,
	"status" varchar NULL,
	attempt_count int4 NULL,
	duration_seconds int8 NULL,
	CONSTRAINT observability_jobs_stats_pkey PRIMARY KEY (job_id)
);
CREATE INDEX observability_jobs_stats__connection_id_created_at__idx ON public.observability_jobs_stats USING btree (connection_id, created_at);
CREATE INDEX observability_jobs_stats__job_id__idx ON public.observability_jobs_stats USING btree (job_id);


-- public.observability_stream_stats definition

-- Drop table

-- DROP TABLE public.observability_stream_stats;

CREATE TABLE public.observability_stream_stats (
	job_id int8 NOT NULL,
	stream_namespace varchar NULL,
	stream_name varchar NOT NULL,
	bytes_loaded int8 NOT NULL,
	records_loaded int8 NOT NULL,
	records_rejected int8 NOT NULL,
	was_backfilled bool NOT NULL,
	was_resumed bool NOT NULL,
	CONSTRAINT observability_stream_stats__job_id__stream_namespace__stream_na UNIQUE (job_id, stream_namespace, stream_name)
);
CREATE INDEX observability_stream_stats__job_id__idx ON public.observability_stream_stats USING btree (job_id);
CREATE UNIQUE INDEX observability_stream_stats__job_id__stream_name__uq ON public.observability_stream_stats USING btree (job_id, stream_name) WHERE (stream_namespace IS NULL);


-- public.organization definition

-- Drop table

-- DROP TABLE public.organization;

CREATE TABLE public.organization (
	id uuid NOT NULL,
	"name" varchar(256) NOT NULL,
	user_id uuid NULL,
	email varchar(256) NOT NULL,
	created_at timestamptz DEFAULT CURRENT_TIMESTAMP NOT NULL,
	updated_at timestamptz DEFAULT CURRENT_TIMESTAMP NOT NULL,
	tombstone bool DEFAULT false NOT NULL,
	CONSTRAINT organization_pkey PRIMARY KEY (id)
);


-- public.scoped_configuration definition

-- Drop table

-- DROP TABLE public.scoped_configuration;

CREATE TABLE public.scoped_configuration (
	id uuid NOT NULL,
	"key" varchar(256) NOT NULL,
	resource_type public."config_resource_type" NULL,
	resource_id uuid NULL,
	"scope_type" public."config_scope_type" NOT NULL,
	scope_id uuid NOT NULL,
	value varchar(256) NOT NULL,
	description text NULL,
	reference_url varchar(256) NULL,
	origin_type public."config_origin_type" NOT NULL,
	origin varchar(256) NOT NULL,
	expires_at date NULL,
	created_at timestamptz DEFAULT CURRENT_TIMESTAMP NOT NULL,
	updated_at timestamptz DEFAULT CURRENT_TIMESTAMP NOT NULL,
	CONSTRAINT scoped_configuration_key_resource_type_resource_id_scope_ty_key UNIQUE (key, resource_type, resource_id, scope_type, scope_id),
	CONSTRAINT scoped_configuration_pkey PRIMARY KEY (id)
);
CREATE INDEX scoped_configuration_origin_idx ON public.scoped_configuration USING btree (origin);


-- public.secret_persistence_config definition

-- Drop table

-- DROP TABLE public.secret_persistence_config;

CREATE TABLE public.secret_persistence_config (
	id uuid NOT NULL,
	scope_id uuid NULL,
	"scope_type" public."secret_persistence_scope_type" DEFAULT 'organization'::secret_persistence_scope_type NOT NULL,
	secret_persistence_config_coordinate varchar(256) NULL,
	"secret_persistence_type" public."secret_persistence_type" NOT NULL,
	created_at timestamptz DEFAULT CURRENT_TIMESTAMP NOT NULL,
	updated_at timestamptz DEFAULT CURRENT_TIMESTAMP NOT NULL,
	CONSTRAINT secret_persistence_config_pkey PRIMARY KEY (id),
	CONSTRAINT secret_persistence_config_scope_id_scope_type_key UNIQUE (scope_id, scope_type)
);


-- public.secret_storage definition

-- Drop table

-- DROP TABLE public.secret_storage;

CREATE TABLE public.secret_storage (
	id uuid NOT NULL,
	"scope_type" public."secret_storage_scope_type" NOT NULL,
	scope_id uuid NOT NULL,
	"descriptor" varchar(256) NOT NULL,
	storage_type public."secret_storage_type" NOT NULL,
	configured_from_environment bool DEFAULT false NOT NULL,
	tombstone bool DEFAULT false NOT NULL,
	created_by uuid NOT NULL,
	updated_by uuid NOT NULL,
	created_at timestamptz DEFAULT CURRENT_TIMESTAMP NOT NULL,
	updated_at timestamptz DEFAULT CURRENT_TIMESTAMP NOT NULL,
	CONSTRAINT secret_storage_pkey PRIMARY KEY (id),
	CONSTRAINT secret_storage_scope_id_scope_type_storage_type_descriptor_key UNIQUE (scope_id, scope_type, storage_type, descriptor)
);


-- public.secrets definition

-- Drop table

-- DROP TABLE public.secrets;

CREATE TABLE public.secrets (
	coordinate text NOT NULL,
	payload text NULL,
	CONSTRAINT secrets_pkey PRIMARY KEY (coordinate)
);


-- public.service_accounts definition

-- Drop table

-- DROP TABLE public.service_accounts;

CREATE TABLE public.service_accounts (
	id uuid NOT NULL,
	"name" varchar NOT NULL,
	secret varchar NOT NULL,
	managed bool NOT NULL,
	created_at timestamptz DEFAULT CURRENT_TIMESTAMP NOT NULL,
	updated_at timestamptz DEFAULT CURRENT_TIMESTAMP NOT NULL,
	CONSTRAINT service_accounts_pkey PRIMARY KEY (id)
);


-- public.stream_reset definition

-- Drop table

-- DROP TABLE public.stream_reset;

CREATE TABLE public.stream_reset (
	id uuid NOT NULL,
	connection_id uuid NOT NULL,
	stream_namespace text NULL,
	stream_name text NOT NULL,
	created_at timestamptz DEFAULT CURRENT_TIMESTAMP NOT NULL,
	updated_at timestamptz DEFAULT CURRENT_TIMESTAMP NOT NULL,
	CONSTRAINT stream_reset_connection_id_stream_name_stream_namespace_key UNIQUE (connection_id, stream_name, stream_namespace)
);
CREATE INDEX connection_id_stream_name_namespace_idx ON public.stream_reset USING btree (connection_id, stream_name, stream_namespace);


-- public.workload definition

-- Drop table

-- DROP TABLE public.workload;

CREATE TABLE public.workload (
	id varchar(256) NOT NULL,
	dataplane_id varchar(256) NULL,
	"status" public."workload_status" NOT NULL,
	created_at timestamptz DEFAULT CURRENT_TIMESTAMP NOT NULL,
	updated_at timestamptz DEFAULT CURRENT_TIMESTAMP NOT NULL,
	last_heartbeat_at timestamptz NULL,
	input_payload text NOT NULL,
	log_path text NOT NULL,
	geography varchar DEFAULT 'AUTO'::character varying NOT NULL,
	mutex_key varchar NULL,
	"type" public."workload_type" NOT NULL,
	termination_source varchar NULL,
	termination_reason text NULL,
	auto_id uuid NULL,
	deadline timestamptz NULL,
	signal_input text NULL,
	dataplane_group varchar(256) NULL,
	priority int4 NULL,
	workspace_id uuid NULL,
	organization_id uuid NULL,
	CONSTRAINT workload_pkey PRIMARY KEY (id)
);
CREATE INDEX active_workload_by_mutex_idx ON public.workload USING btree (mutex_key) WHERE (status = ANY (ARRAY['pending'::workload_status, 'claimed'::workload_status, 'launched'::workload_status, 'running'::workload_status]));
CREATE INDEX workload_deadline_idx ON public.workload USING btree (deadline) WHERE (deadline IS NOT NULL);
CREATE INDEX workload_pending_status_by_dataplane_group_idx ON public.workload USING btree (status, dataplane_group) WHERE (status = 'pending'::workload_status);
CREATE INDEX workload_status_idx ON public.workload USING btree (status);


-- public.workload_queue definition

-- Drop table

-- DROP TABLE public.workload_queue;

CREATE TABLE public.workload_queue (
	id uuid NOT NULL,
	dataplane_group varchar(256) NOT NULL,
	priority int4 NOT NULL,
	workload_id varchar(256) NOT NULL,
	poll_deadline timestamptz DEFAULT CURRENT_TIMESTAMP NOT NULL,
	acked_at timestamptz NULL,
	created_at timestamptz DEFAULT CURRENT_TIMESTAMP NOT NULL,
	updated_at timestamptz DEFAULT CURRENT_TIMESTAMP NOT NULL,
	CONSTRAINT uniq_workload_id UNIQUE (workload_id),
	CONSTRAINT workload_queue_pkey PRIMARY KEY (id)
);
CREATE INDEX dataplane_group_priority_poll_deadline_idx ON public.workload_queue USING btree (dataplane_group, priority, poll_deadline) WHERE (acked_at IS NULL);
CREATE INDEX workload_id_idx ON public.workload_queue USING btree (workload_id);


-- public.active_declarative_manifest definition

-- Drop table

-- DROP TABLE public.active_declarative_manifest;

CREATE TABLE public.active_declarative_manifest (
	actor_definition_id uuid NOT NULL,
	"version" int8 NOT NULL,
	created_at timestamptz DEFAULT CURRENT_TIMESTAMP NOT NULL,
	updated_at timestamptz DEFAULT CURRENT_TIMESTAMP NOT NULL,
	CONSTRAINT active_declarative_manifest_pkey PRIMARY KEY (actor_definition_id),
	CONSTRAINT active_declarative_manifest_actor_definition_id_version_fkey FOREIGN KEY (actor_definition_id,"version") REFERENCES public.declarative_manifest(actor_definition_id,"version")
);


-- public.dataplane_group definition

-- Drop table

-- DROP TABLE public.dataplane_group;

CREATE TABLE public.dataplane_group (
	id uuid NOT NULL,
	organization_id uuid NOT NULL,
	"name" varchar(255) NOT NULL,
	enabled bool DEFAULT true NOT NULL,
	created_at timestamptz DEFAULT CURRENT_TIMESTAMP NOT NULL,
	updated_at timestamptz DEFAULT CURRENT_TIMESTAMP NOT NULL,
	tombstone bool DEFAULT false NOT NULL,
	CONSTRAINT dataplane_group_organization_id_name_key UNIQUE (organization_id, name),
	CONSTRAINT dataplane_group_pkey PRIMARY KEY (id),
	CONSTRAINT dataplane_group_organization_id_fkey FOREIGN KEY (organization_id) REFERENCES public.organization(id) ON DELETE CASCADE
);


-- public.normalization_summaries definition

-- Drop table

-- DROP TABLE public.normalization_summaries;

CREATE TABLE public.normalization_summaries (
	id uuid NOT NULL,
	attempt_id int8 NOT NULL,
	start_time timestamptz NULL,
	end_time timestamptz NULL,
	failures jsonb NULL,
	created_at timestamptz DEFAULT CURRENT_TIMESTAMP NOT NULL,
	updated_at timestamptz DEFAULT CURRENT_TIMESTAMP NOT NULL,
	CONSTRAINT normalization_summaries_pkey PRIMARY KEY (id),
	CONSTRAINT normalization_summaries_attempt_id_fkey FOREIGN KEY (attempt_id) REFERENCES public.attempts(id) ON DELETE CASCADE
);
CREATE INDEX normalization_summary_attempt_id_idx ON public.normalization_summaries USING btree (attempt_id);


-- public.organization_email_domain definition

-- Drop table

-- DROP TABLE public.organization_email_domain;

CREATE TABLE public.organization_email_domain (
	id uuid NOT NULL,
	organization_id uuid NOT NULL,
	email_domain varchar(256) NOT NULL,
	created_at timestamptz DEFAULT CURRENT_TIMESTAMP NOT NULL,
	CONSTRAINT organization_email_domain_pkey PRIMARY KEY (id),
	CONSTRAINT organization_id_email_domain_key UNIQUE (organization_id, email_domain),
	CONSTRAINT organization_email_domain_organization_id_fkey FOREIGN KEY (organization_id) REFERENCES public.organization(id) ON DELETE CASCADE
);
CREATE INDEX organization_email_domain_email_domain_idx ON public.organization_email_domain USING btree (email_domain);
CREATE INDEX organization_email_domain_organization_id_idx ON public.organization_email_domain USING btree (organization_id);


-- public.organization_payment_config definition

-- Drop table

-- DROP TABLE public.organization_payment_config;

CREATE TABLE public.organization_payment_config (
	organization_id uuid NOT NULL,
	payment_provider_id varchar(256) NULL,
	"payment_status" public."payment_status" DEFAULT 'uninitialized'::payment_status NOT NULL,
	grace_period_end_at timestamptz NULL,
	"usage_category_override" public."usage_category_override" NULL,
	created_at timestamptz DEFAULT CURRENT_TIMESTAMP NOT NULL,
	updated_at timestamptz DEFAULT CURRENT_TIMESTAMP NOT NULL,
	"subscription_status" public."subscription_status" DEFAULT 'pre_subscription'::subscription_status NOT NULL,
	CONSTRAINT organization_payment_config_payment_provider_id_key UNIQUE (payment_provider_id),
	CONSTRAINT organization_payment_config_pkey PRIMARY KEY (organization_id),
	CONSTRAINT organization_payment_config_organization_id_fkey FOREIGN KEY (organization_id) REFERENCES public.organization(id) ON DELETE CASCADE
);
CREATE INDEX organization_payment_config_grace_period_end_at_idx ON public.organization_payment_config USING btree (grace_period_end_at);
CREATE INDEX organization_payment_config_payment_provider_id_idx ON public.organization_payment_config USING btree (payment_provider_id);
CREATE INDEX organization_payment_config_payment_status_idx ON public.organization_payment_config USING btree (payment_status);


-- public.retry_states definition

-- Drop table

-- DROP TABLE public.retry_states;

CREATE TABLE public.retry_states (
	id uuid NOT NULL,
	connection_id uuid NOT NULL,
	job_id int8 NOT NULL,
	created_at timestamptz DEFAULT CURRENT_TIMESTAMP NOT NULL,
	updated_at timestamptz DEFAULT CURRENT_TIMESTAMP NOT NULL,
	successive_complete_failures int4 NOT NULL,
	total_complete_failures int4 NOT NULL,
	successive_partial_failures int4 NOT NULL,
	total_partial_failures int4 NOT NULL,
	CONSTRAINT retry_states_pkey PRIMARY KEY (id),
	CONSTRAINT uniq_job_id UNIQUE (job_id),
	CONSTRAINT retry_states_job_id_fkey FOREIGN KEY (job_id) REFERENCES public.jobs(id) ON DELETE CASCADE
);
CREATE INDEX retry_state_connection_id_idx ON public.retry_states USING btree (connection_id);
CREATE INDEX retry_state_job_id_idx ON public.retry_states USING btree (job_id);


-- public.secret_config definition

-- Drop table

-- DROP TABLE public.secret_config;

CREATE TABLE public.secret_config (
	id uuid NOT NULL,
	secret_storage_id uuid NOT NULL,
	"descriptor" varchar(256) NOT NULL,
	external_coordinate varchar(256) NOT NULL,
	tombstone bool DEFAULT false NOT NULL,
	created_by uuid NULL,
	updated_by uuid NULL,
	created_at timestamptz DEFAULT CURRENT_TIMESTAMP NOT NULL,
	updated_at timestamptz DEFAULT CURRENT_TIMESTAMP NOT NULL,
	airbyte_managed bool NOT NULL,
	CONSTRAINT secret_config_pkey PRIMARY KEY (id),
	CONSTRAINT secret_config_secret_storage_id_descriptor_key UNIQUE (secret_storage_id, descriptor),
	CONSTRAINT secret_config_secret_storage_id_external_coordinate_key UNIQUE (secret_storage_id, external_coordinate),
	CONSTRAINT secret_config_secret_storage_id_fkey FOREIGN KEY (secret_storage_id) REFERENCES public.secret_storage(id)
);


-- public.secret_reference definition

-- Drop table

-- DROP TABLE public.secret_reference;

CREATE TABLE public.secret_reference (
	id uuid NOT NULL,
	secret_config_id uuid NOT NULL,
	"scope_type" public."secret_reference_scope_type" NOT NULL,
	scope_id uuid NOT NULL,
	hydration_path text NULL,
	created_at timestamptz DEFAULT CURRENT_TIMESTAMP NOT NULL,
	updated_at timestamptz DEFAULT CURRENT_TIMESTAMP NOT NULL,
	CONSTRAINT secret_reference_pkey PRIMARY KEY (id),
	CONSTRAINT secret_reference_secret_config_id_fkey FOREIGN KEY (secret_config_id) REFERENCES public.secret_config(id)
);
CREATE UNIQUE INDEX secret_reference_scope_type_scope_id_hydration_path_idx ON public.secret_reference USING btree (scope_type, scope_id, COALESCE(hydration_path, ''::text));
CREATE INDEX secret_reference_secret_config_id_idx ON public.secret_reference USING btree (secret_config_id);


-- public.sso_config definition

-- Drop table

-- DROP TABLE public.sso_config;

CREATE TABLE public.sso_config (
	id uuid NOT NULL,
	organization_id uuid NOT NULL,
	keycloak_realm varchar(256) NOT NULL,
	created_at timestamptz DEFAULT CURRENT_TIMESTAMP NOT NULL,
	updated_at timestamptz DEFAULT CURRENT_TIMESTAMP NOT NULL,
	CONSTRAINT sso_config_keycloak_realm_key UNIQUE (keycloak_realm),
	CONSTRAINT sso_config_organization_id_key UNIQUE (organization_id),
	CONSTRAINT sso_config_pkey PRIMARY KEY (id),
	CONSTRAINT sso_config_organization_id_fkey FOREIGN KEY (organization_id) REFERENCES public.organization(id) ON DELETE CASCADE
);
CREATE INDEX sso_config_keycloak_realm_idx ON public.sso_config USING btree (keycloak_realm);
CREATE INDEX sso_config_organization_id_idx ON public.sso_config USING btree (organization_id);


-- public.stream_attempt_metadata definition

-- Drop table

-- DROP TABLE public.stream_attempt_metadata;

CREATE TABLE public.stream_attempt_metadata (
	id uuid NOT NULL,
	attempt_id int8 NOT NULL,
	stream_namespace varchar NULL,
	stream_name varchar NOT NULL,
	was_backfilled bool DEFAULT false NOT NULL,
	was_resumed bool DEFAULT false NOT NULL,
	CONSTRAINT stream_attempt_metadata_pkey PRIMARY KEY (id),
	CONSTRAINT stream_attempt_metadata_attempt_id_fkey FOREIGN KEY (attempt_id) REFERENCES public.attempts(id) ON DELETE CASCADE
);
CREATE INDEX stream_attempt_metadata__attempt_id_idx ON public.stream_attempt_metadata USING btree (attempt_id);
CREATE UNIQUE INDEX stream_attempt_metadata__attempt_id_name_idx ON public.stream_attempt_metadata USING btree (attempt_id, stream_name) WHERE (stream_namespace IS NULL);
CREATE UNIQUE INDEX stream_attempt_metadata__attempt_id_name_namespace_idx ON public.stream_attempt_metadata USING btree (attempt_id, stream_namespace, stream_name) WHERE (stream_namespace IS NOT NULL);


-- public.stream_stats definition

-- Drop table

-- DROP TABLE public.stream_stats;

CREATE TABLE public.stream_stats (
	id uuid NOT NULL,
	attempt_id int8 NOT NULL,
	stream_namespace varchar NULL,
	stream_name varchar NOT NULL,
	records_emitted int8 NULL,
	bytes_emitted int8 NULL,
	estimated_records int8 NULL,
	estimated_bytes int8 NULL,
	created_at timestamptz DEFAULT CURRENT_TIMESTAMP NOT NULL,
	updated_at timestamptz DEFAULT CURRENT_TIMESTAMP NOT NULL,
	bytes_committed int8 NULL,
	records_committed int8 NULL,
	connection_id uuid NULL,
	records_rejected int8 NULL,
	CONSTRAINT stream_stats_pkey PRIMARY KEY (id),
	CONSTRAINT uniq_stream_attempt UNIQUE (attempt_id, stream_name, stream_namespace),
	CONSTRAINT stream_stats_attempt_id_fkey FOREIGN KEY (attempt_id) REFERENCES public.attempts(id) ON DELETE CASCADE
);
CREATE INDEX index ON public.stream_stats USING btree (attempt_id);


-- public.stream_statuses definition

-- Drop table

-- DROP TABLE public.stream_statuses;

CREATE TABLE public.stream_statuses (
	id uuid NOT NULL,
	workspace_id uuid NOT NULL,
	connection_id uuid NOT NULL,
	job_id int8 NOT NULL,
	stream_namespace varchar NULL,
	stream_name varchar NOT NULL,
	created_at timestamptz DEFAULT CURRENT_TIMESTAMP NOT NULL,
	updated_at timestamptz DEFAULT CURRENT_TIMESTAMP NOT NULL,
	attempt_number int4 NOT NULL,
	job_type public."job_stream_status_job_type" NOT NULL,
	run_state public."job_stream_status_run_state" NOT NULL,
	incomplete_run_cause public."job_stream_status_incomplete_run_cause" NULL,
	transitioned_at timestamptz NOT NULL,
	metadata jsonb NULL,
	CONSTRAINT stream_statuses_pkey PRIMARY KEY (id),
	CONSTRAINT stream_statuses_job_id_fkey FOREIGN KEY (job_id) REFERENCES public.jobs(id) ON DELETE CASCADE
);
CREATE INDEX stream_status_connection_id_idx ON public.stream_statuses USING btree (connection_id);
CREATE INDEX stream_status_job_id_idx ON public.stream_statuses USING btree (job_id);


-- public.sync_stats definition

-- Drop table

-- DROP TABLE public.sync_stats;

CREATE TABLE public.sync_stats (
	id uuid NOT NULL,
	attempt_id int8 NOT NULL,
	records_emitted int8 NULL,
	bytes_emitted int8 NULL,
	source_state_messages_emitted int8 NULL,
	destination_state_messages_emitted int8 NULL,
	records_committed int8 NULL,
	mean_seconds_before_source_state_message_emitted int8 NULL,
	max_seconds_before_source_state_message_emitted int8 NULL,
	mean_seconds_between_state_message_emitted_and_committed int8 NULL,
	max_seconds_between_state_message_emitted_and_committed int8 NULL,
	created_at timestamptz DEFAULT CURRENT_TIMESTAMP NOT NULL,
	updated_at timestamptz DEFAULT CURRENT_TIMESTAMP NOT NULL,
	estimated_records int8 NULL,
	estimated_bytes int8 NULL,
	bytes_committed int8 NULL,
	records_rejected int8 NULL,
	CONSTRAINT sync_stats_pkey PRIMARY KEY (id),
	CONSTRAINT sync_stats_attempt_id_fkey FOREIGN KEY (attempt_id) REFERENCES public.attempts(id) ON DELETE CASCADE
);
CREATE INDEX attempt_id_idx ON public.sync_stats USING btree (attempt_id);


-- public.workload_label definition

-- Drop table

-- DROP TABLE public.workload_label;

CREATE TABLE public.workload_label (
	id uuid NOT NULL,
	workload_id varchar(256) NOT NULL,
	"key" varchar(256) NOT NULL,
	value varchar(256) NOT NULL,
	CONSTRAINT workload_label_pkey PRIMARY KEY (id),
	CONSTRAINT workload_label_workload_id_key_key UNIQUE (workload_id, key),
	CONSTRAINT workload_label_workload_id_fkey FOREIGN KEY (workload_id) REFERENCES public.workload(id)
);
CREATE INDEX workload_label_workload_id_idx ON public.workload_label USING btree (workload_id);


-- public.workspace definition

-- Drop table

-- DROP TABLE public.workspace;

CREATE TABLE public.workspace (
	id uuid NOT NULL,
	customer_id uuid NULL,
	"name" varchar(256) NOT NULL,
	slug varchar(256) NOT NULL,
	email varchar(256) NULL,
	initial_setup_complete bool NOT NULL,
	anonymous_data_collection bool NULL,
	send_newsletter bool NULL,
	send_security_updates bool NULL,
	display_setup_wizard bool NULL,
	tombstone bool DEFAULT false NOT NULL,
	notifications jsonb NULL,
	first_sync_complete bool NULL,
	feedback_complete bool NULL,
	created_at timestamptz DEFAULT CURRENT_TIMESTAMP NOT NULL,
	updated_at timestamptz DEFAULT CURRENT_TIMESTAMP NOT NULL,
	webhook_operation_configs jsonb NULL,
	notification_settings jsonb NULL,
	organization_id uuid NOT NULL,
	dataplane_group_id uuid NOT NULL,
	CONSTRAINT workspace_pkey PRIMARY KEY (id),
	CONSTRAINT workspace_organization_id_fkey FOREIGN KEY (organization_id) REFERENCES public.organization(id)
);


-- public.workspace_service_account definition

-- Drop table

-- DROP TABLE public.workspace_service_account;

CREATE TABLE public.workspace_service_account (
	workspace_id uuid NOT NULL,
	service_account_id varchar(31) NOT NULL,
	service_account_email varchar(256) NOT NULL,
	json_credential jsonb NOT NULL,
	hmac_key jsonb NOT NULL,
	created_at timestamptz DEFAULT CURRENT_TIMESTAMP NOT NULL,
	updated_at timestamptz DEFAULT CURRENT_TIMESTAMP NOT NULL,
	CONSTRAINT workspace_service_account_pkey PRIMARY KEY (workspace_id, service_account_id),
	CONSTRAINT workspace_service_account_workspace_id_fkey FOREIGN KEY (workspace_id) REFERENCES public.workspace(id) ON DELETE CASCADE
);


-- public.commands definition

-- Drop table

-- DROP TABLE public.commands;

CREATE TABLE public.commands (
	id varchar NOT NULL,
	workload_id varchar NOT NULL,
	command_type varchar NOT NULL,
	command_input jsonb NOT NULL,
	workspace_id uuid NOT NULL,
	organization_id uuid NOT NULL,
	created_at timestamptz DEFAULT CURRENT_TIMESTAMP NOT NULL,
	updated_at timestamptz DEFAULT CURRENT_TIMESTAMP NOT NULL,
	CONSTRAINT commands_pkey PRIMARY KEY (id),
	CONSTRAINT commands_organization_id_fkey FOREIGN KEY (organization_id) REFERENCES public.organization(id) ON DELETE CASCADE,
	CONSTRAINT commands_workload_id_fkey FOREIGN KEY (workload_id) REFERENCES public.workload(id) ON DELETE CASCADE,
	CONSTRAINT commands_workspace_id_fkey FOREIGN KEY (workspace_id) REFERENCES public.workspace(id) ON DELETE CASCADE
);


-- public.dataplane definition

-- Drop table

-- DROP TABLE public.dataplane;

CREATE TABLE public.dataplane (
	id uuid NOT NULL,
	dataplane_group_id uuid NOT NULL,
	"name" varchar(255) NOT NULL,
	enabled bool DEFAULT true NOT NULL,
	created_at timestamptz DEFAULT CURRENT_TIMESTAMP NOT NULL,
	updated_at timestamptz DEFAULT CURRENT_TIMESTAMP NOT NULL,
	tombstone bool DEFAULT false NOT NULL,
	service_account_id uuid NULL,
	CONSTRAINT dataplane_pkey PRIMARY KEY (id),
	CONSTRAINT dataplane_dataplane_group_id_fkey FOREIGN KEY (dataplane_group_id) REFERENCES public.dataplane_group(id) ON DELETE CASCADE,
	CONSTRAINT dataplane_service_account_id_fkey FOREIGN KEY (service_account_id) REFERENCES public.service_accounts(id) ON DELETE CASCADE
);


-- public.dataplane_client_credentials definition

-- Drop table

-- DROP TABLE public.dataplane_client_credentials;

CREATE TABLE public.dataplane_client_credentials (
	id uuid NOT NULL,
	dataplane_id uuid NOT NULL,
	client_id varchar NOT NULL,
	client_secret varchar NOT NULL,
	created_at timestamptz DEFAULT CURRENT_TIMESTAMP NOT NULL,
	CONSTRAINT dataplane_client_credentials_client_id_key UNIQUE (client_id),
	CONSTRAINT dataplane_client_credentials_dataplane_id_client_id_client__key UNIQUE (dataplane_id, client_id, client_secret),
	CONSTRAINT dataplane_client_credentials_pkey PRIMARY KEY (id),
	CONSTRAINT dataplane_client_credentials_dataplane_id_fkey FOREIGN KEY (dataplane_id) REFERENCES public.dataplane(id) ON DELETE CASCADE
);


-- public.operation definition

-- Drop table

-- DROP TABLE public.operation;

CREATE TABLE public.operation (
	id uuid NOT NULL,
	workspace_id uuid NOT NULL,
	"name" varchar(256) NOT NULL,
	"operator_type" public."operator_type" NOT NULL,
	operator_normalization jsonb NULL,
	operator_dbt jsonb NULL,
	tombstone bool DEFAULT false NOT NULL,
	created_at timestamptz DEFAULT CURRENT_TIMESTAMP NOT NULL,
	updated_at timestamptz DEFAULT CURRENT_TIMESTAMP NOT NULL,
	operator_webhook jsonb NULL,
	CONSTRAINT operation_pkey PRIMARY KEY (id),
	CONSTRAINT operation_workspace_id_fkey FOREIGN KEY (workspace_id) REFERENCES public.workspace(id) ON DELETE CASCADE
);


-- public.orchestration definition

-- Drop table

-- DROP TABLE public.orchestration;

CREATE TABLE public.orchestration (
	id uuid NOT NULL,
	version_id uuid NOT NULL,
	workspace_id uuid NOT NULL,
	"name" varchar NOT NULL,
	schedule jsonb NULL,
	created_at timestamptz DEFAULT CURRENT_TIMESTAMP NOT NULL,
	updated_at timestamptz DEFAULT CURRENT_TIMESTAMP NOT NULL,
	tombstone bool DEFAULT false NOT NULL,
	CONSTRAINT orchestration_pkey PRIMARY KEY (id, version_id),
	CONSTRAINT orchestration_workspace_id_fkey FOREIGN KEY (workspace_id) REFERENCES public.workspace(id) ON DELETE CASCADE
);
CREATE INDEX orchestration_name_idx ON public.orchestration USING btree (name);
CREATE INDEX orchestration_workspace_id_idx ON public.orchestration USING btree (workspace_id);


-- public.orchestration_run definition

-- Drop table

-- DROP TABLE public.orchestration_run;

CREATE TABLE public.orchestration_run (
	id uuid NOT NULL,
	orchestration_id uuid NOT NULL,
	orchestration_version_id uuid NOT NULL,
	"status" public."orchestration_run_status" NOT NULL,
	created_at timestamptz DEFAULT CURRENT_TIMESTAMP NOT NULL,
	updated_at timestamptz DEFAULT CURRENT_TIMESTAMP NOT NULL,
	CONSTRAINT orchestration_run_pkey PRIMARY KEY (id),
	CONSTRAINT orchestration_run_orchestration_id_orchestration_version_i_fkey FOREIGN KEY (orchestration_id,orchestration_version_id) REFERENCES public.orchestration(id,version_id) ON DELETE CASCADE
);
CREATE INDEX orchestration_run_orchestration_id_idx ON public.orchestration_run USING btree (orchestration_id);
CREATE INDEX orchestration_run_status_idx ON public.orchestration_run USING btree (status);


-- public.orchestration_task definition

-- Drop table

-- DROP TABLE public.orchestration_task;

CREATE TABLE public.orchestration_task (
	id uuid NOT NULL,
	orchestration_id uuid NOT NULL,
	orchestration_version_id uuid NOT NULL,
	"type" public."orchestration_task_type" NOT NULL,
	scope_id uuid NOT NULL,
	depends_on _varchar NOT NULL,
	created_at timestamptz DEFAULT CURRENT_TIMESTAMP NOT NULL,
	"name" varchar NOT NULL,
	CONSTRAINT orchestration_task_pkey PRIMARY KEY (id),
	CONSTRAINT orchestration_task_orchestration_id_orchestration_version__fkey FOREIGN KEY (orchestration_id,orchestration_version_id) REFERENCES public.orchestration(id,version_id) ON DELETE CASCADE
);
CREATE UNIQUE INDEX name_unique_key ON public.orchestration_task USING btree (orchestration_id, orchestration_version_id, name);


-- public.orchestration_task_run definition

-- Drop table

-- DROP TABLE public.orchestration_task_run;

CREATE TABLE public.orchestration_task_run (
	id uuid NOT NULL,
	orchestration_run_id uuid NOT NULL,
	"status" public."orchestration_task_run_status" NOT NULL,
	task_id uuid NOT NULL,
	task_ref_id varchar NOT NULL,
	CONSTRAINT orchestration_task_run_pkey PRIMARY KEY (id),
	CONSTRAINT orchestration_task_run_orchestration_run_id_fkey FOREIGN KEY (orchestration_run_id) REFERENCES public.orchestration_run(id) ON DELETE CASCADE
);
CREATE INDEX orchestration_task_run_orchestration_run_id_idx ON public.orchestration_task_run USING btree (orchestration_run_id);
CREATE INDEX orchestration_task_run_status_idx ON public.orchestration_task_run USING btree (status);
CREATE INDEX orchestration_task_run_task_id_idx ON public.orchestration_task_run USING btree (task_id);


-- public.tag definition

-- Drop table

-- DROP TABLE public.tag;

CREATE TABLE public.tag (
	id uuid NOT NULL,
	workspace_id uuid NOT NULL,
	"name" varchar NOT NULL,
	color bpchar(6) NOT NULL,
	created_at timestamptz DEFAULT CURRENT_TIMESTAMP NOT NULL,
	updated_at timestamptz DEFAULT CURRENT_TIMESTAMP NOT NULL,
	CONSTRAINT tag_name_workspace_id_key UNIQUE (name, workspace_id),
	CONSTRAINT tag_pkey PRIMARY KEY (id),
	CONSTRAINT valid_hex_color CHECK ((color ~ '^[0-9A-Fa-f]{6}$'::text)),
	CONSTRAINT tag_workspace_id_fkey FOREIGN KEY (workspace_id) REFERENCES public.workspace(id) ON DELETE CASCADE
);
CREATE INDEX tag_workspace_id_idx ON public.tag USING btree (workspace_id);


-- public."user" definition

-- Drop table

-- DROP TABLE public."user";

CREATE TABLE public."user" (
	id uuid NOT NULL,
	"name" varchar(256) NOT NULL,
	default_workspace_id uuid NULL,
	"status" public."status" NULL,
	company_name varchar(256) NULL,
	email varchar(256) NOT NULL,
	news bool NULL,
	ui_metadata jsonb NULL,
	created_at timestamptz DEFAULT CURRENT_TIMESTAMP NOT NULL,
	updated_at timestamptz DEFAULT CURRENT_TIMESTAMP NOT NULL,
	CONSTRAINT user_pkey PRIMARY KEY (id),
	CONSTRAINT user_default_workspace_id_fkey FOREIGN KEY (default_workspace_id) REFERENCES public.workspace(id) ON DELETE SET NULL
);
CREATE INDEX user_email_idx ON public."user" USING btree (email);
CREATE UNIQUE INDEX user_email_unique_key ON public."user" USING btree (lower((email)::text));


-- public.user_invitation definition

-- Drop table

-- DROP TABLE public.user_invitation;

CREATE TABLE public.user_invitation (
	id uuid NOT NULL,
	invite_code varchar(256) NOT NULL,
	inviter_user_id uuid NOT NULL,
	invited_email varchar(256) NOT NULL,
	"permission_type" public."permission_type" NOT NULL,
	"status" public."invitation_status" NOT NULL,
	created_at timestamptz DEFAULT CURRENT_TIMESTAMP NOT NULL,
	updated_at timestamptz DEFAULT CURRENT_TIMESTAMP NOT NULL,
	scope_id uuid NOT NULL,
	"scope_type" public."scope_type" NOT NULL,
	accepted_by_user_id uuid NULL,
	expires_at timestamp NOT NULL,
	CONSTRAINT user_invitation_invite_code_key UNIQUE (invite_code),
	CONSTRAINT user_invitation_pkey PRIMARY KEY (id),
	CONSTRAINT user_invitation_scope_permission_mismatch CHECK ((((scope_type = 'workspace'::scope_type) AND (permission_type = ANY (ARRAY['workspace_admin'::permission_type, 'workspace_editor'::permission_type, 'workspace_reader'::permission_type, 'workspace_runner'::permission_type]))) OR ((scope_type = 'organization'::scope_type) AND (permission_type = ANY (ARRAY['organization_admin'::permission_type, 'organization_editor'::permission_type, 'organization_runner'::permission_type, 'organization_reader'::permission_type]))))),
	CONSTRAINT user_invitation_accepted_by_user_id_fkey FOREIGN KEY (accepted_by_user_id) REFERENCES public."user"(id) ON DELETE CASCADE,
	CONSTRAINT user_invitation_inviter_user_id_fkey FOREIGN KEY (inviter_user_id) REFERENCES public."user"(id)
);
CREATE INDEX user_invitation_accepted_by_user_id_index ON public.user_invitation USING btree (accepted_by_user_id);
CREATE INDEX user_invitation_expires_at_index ON public.user_invitation USING btree (expires_at);
CREATE INDEX user_invitation_invite_code_idx ON public.user_invitation USING btree (invite_code);
CREATE INDEX user_invitation_invited_email_idx ON public.user_invitation USING btree (invited_email);
CREATE INDEX user_invitation_scope_id_index ON public.user_invitation USING btree (scope_id);
CREATE INDEX user_invitation_scope_type_and_scope_id_index ON public.user_invitation USING btree (scope_type, scope_id);


-- public.auth_user definition

-- Drop table

-- DROP TABLE public.auth_user;

CREATE TABLE public.auth_user (
	id uuid NOT NULL,
	user_id uuid NOT NULL,
	auth_user_id varchar(256) NOT NULL,
	"auth_provider" public."auth_provider" NOT NULL,
	created_at timestamptz DEFAULT CURRENT_TIMESTAMP NOT NULL,
	updated_at timestamptz DEFAULT CURRENT_TIMESTAMP NOT NULL,
	CONSTRAINT auth_user_auth_user_id_auth_provider_key UNIQUE (auth_user_id, auth_provider),
	CONSTRAINT auth_user_pkey PRIMARY KEY (id),
	CONSTRAINT auth_user_user_id_fkey FOREIGN KEY (user_id) REFERENCES public."user"(id) ON DELETE CASCADE
);


-- public."permission" definition

-- Drop table

-- DROP TABLE public."permission";

CREATE TABLE public."permission" (
	id uuid NOT NULL,
	user_id uuid NULL,
	workspace_id uuid NULL,
	created_at timestamptz DEFAULT CURRENT_TIMESTAMP NOT NULL,
	updated_at timestamptz DEFAULT CURRENT_TIMESTAMP NOT NULL,
	organization_id uuid NULL,
	"permission_type" public."permission_type" NOT NULL,
	service_account_id uuid NULL,
	CONSTRAINT permission_check_access_type CHECK (((workspace_id IS NULL) OR (organization_id IS NULL))),
	CONSTRAINT permission_pkey PRIMARY KEY (id),
	CONSTRAINT permission_unique_user_organization UNIQUE (user_id, organization_id),
	CONSTRAINT permission_unique_user_workspace UNIQUE (user_id, workspace_id),
	CONSTRAINT permission_organization_id_fkey FOREIGN KEY (organization_id) REFERENCES public.organization(id) ON DELETE CASCADE,
	CONSTRAINT permission_service_account_id_fkey FOREIGN KEY (service_account_id) REFERENCES public.service_accounts(id) ON DELETE CASCADE,
	CONSTRAINT permission_user_id_fkey FOREIGN KEY (user_id) REFERENCES public."user"(id) ON DELETE CASCADE,
	CONSTRAINT permission_workspace_id_fkey FOREIGN KEY (workspace_id) REFERENCES public.workspace(id) ON DELETE CASCADE
);
CREATE INDEX permission_organization_id_idx ON public.permission USING btree (organization_id);
CREATE INDEX permission_service_account_id_index ON public.permission USING btree (service_account_id);
CREATE INDEX permission_user_id_idx ON public.permission USING btree (user_id);
CREATE INDEX permission_workspace_id_idx ON public.permission USING btree (workspace_id);


-- public.actor definition

-- Drop table

-- DROP TABLE public.actor;

CREATE TABLE public.actor (
	id uuid NOT NULL,
	workspace_id uuid NOT NULL,
	actor_definition_id uuid NOT NULL,
	"name" varchar(256) NOT NULL,
	"configuration" jsonb NOT NULL,
	"actor_type" public."actor_type" NOT NULL,
	tombstone bool DEFAULT false NOT NULL,
	created_at timestamptz DEFAULT CURRENT_TIMESTAMP NOT NULL,
	updated_at timestamptz DEFAULT CURRENT_TIMESTAMP NOT NULL,
	resource_requirements jsonb NULL,
	CONSTRAINT actor_pkey PRIMARY KEY (id)
);
CREATE INDEX actor_actor_definition_id_idx ON public.actor USING btree (actor_definition_id);
CREATE INDEX actor_workspace_id_idx ON public.actor USING btree (workspace_id);


-- public.actor_catalog_fetch_event definition

-- Drop table

-- DROP TABLE public.actor_catalog_fetch_event;

CREATE TABLE public.actor_catalog_fetch_event (
	id uuid NOT NULL,
	actor_catalog_id uuid NOT NULL,
	actor_id uuid NOT NULL,
	config_hash varchar(32) NOT NULL,
	actor_version varchar(256) NOT NULL,
	created_at timestamptz DEFAULT CURRENT_TIMESTAMP NOT NULL,
	modified_at timestamptz DEFAULT CURRENT_TIMESTAMP NOT NULL,
	CONSTRAINT actor_catalog_fetch_event_pkey PRIMARY KEY (id)
);
CREATE INDEX actor_catalog_fetch_event_actor_catalog_id_idx ON public.actor_catalog_fetch_event USING btree (actor_catalog_id);
CREATE INDEX actor_catalog_fetch_event_actor_id_idx ON public.actor_catalog_fetch_event USING btree (actor_id);


-- public.actor_definition definition

-- Drop table

-- DROP TABLE public.actor_definition;

CREATE TABLE public.actor_definition (
	id uuid NOT NULL,
	"name" varchar(256) NOT NULL,
	icon varchar(256) NULL,
	"actor_type" public."actor_type" NOT NULL,
	"source_type" public."source_type" NULL,
	created_at timestamptz DEFAULT CURRENT_TIMESTAMP NOT NULL,
	updated_at timestamptz DEFAULT CURRENT_TIMESTAMP NOT NULL,
	tombstone bool DEFAULT false NOT NULL,
	resource_requirements jsonb NULL,
	public bool DEFAULT false NOT NULL,
	custom bool DEFAULT false NOT NULL,
	max_seconds_between_messages int4 NULL, -- Define the number of seconds allowed between 2 messages emitted by the connector before timing out
	default_version_id uuid NULL,
	icon_url varchar(256) NULL,
	metrics jsonb NULL,
	enterprise bool DEFAULT false NOT NULL,
	CONSTRAINT actor_definition_pkey PRIMARY KEY (id)
);

-- Column comments

COMMENT ON COLUMN public.actor_definition.max_seconds_between_messages IS 'Define the number of seconds allowed between 2 messages emitted by the connector before timing out';


-- public.actor_definition_breaking_change definition

-- Drop table

-- DROP TABLE public.actor_definition_breaking_change;

CREATE TABLE public.actor_definition_breaking_change (
	actor_definition_id uuid NOT NULL,
	"version" varchar(256) NOT NULL,
	migration_documentation_url varchar(256) NOT NULL,
	upgrade_deadline date NOT NULL,
	message text NOT NULL,
	created_at timestamptz DEFAULT CURRENT_TIMESTAMP NOT NULL,
	updated_at timestamptz DEFAULT CURRENT_TIMESTAMP NOT NULL,
	scoped_impact jsonb NULL,
	deadline_action varchar(256) NULL,
	CONSTRAINT actor_definition_breaking_change_pkey PRIMARY KEY (actor_definition_id, version)
);


-- public.actor_definition_config_injection definition

-- Drop table

-- DROP TABLE public.actor_definition_config_injection;

CREATE TABLE public.actor_definition_config_injection (
	json_to_inject jsonb NOT NULL,
	injection_path varchar NOT NULL,
	actor_definition_id uuid NOT NULL,
	created_at timestamptz DEFAULT CURRENT_TIMESTAMP NOT NULL,
	updated_at timestamptz DEFAULT CURRENT_TIMESTAMP NOT NULL,
	CONSTRAINT actor_definition_config_injection_pkey PRIMARY KEY (actor_definition_id, injection_path)
);


-- public.actor_definition_version definition

-- Drop table

-- DROP TABLE public.actor_definition_version;

CREATE TABLE public.actor_definition_version (
	id uuid NOT NULL,
	actor_definition_id uuid NOT NULL,
	created_at timestamptz DEFAULT CURRENT_TIMESTAMP NOT NULL,
	updated_at timestamptz DEFAULT CURRENT_TIMESTAMP NOT NULL,
	documentation_url varchar(256) NULL,
	docker_repository varchar(256) NOT NULL,
	docker_image_tag varchar(256) NOT NULL,
	spec jsonb NOT NULL,
	protocol_version varchar(256) NULL,
	release_date date NULL,
	normalization_repository varchar(256) NULL,
	normalization_tag varchar(256) NULL,
	supports_dbt bool NULL,
	normalization_integration_type varchar(256) NULL,
	allowed_hosts jsonb NULL,
	suggested_streams jsonb NULL,
	"release_stage" public."release_stage" NULL,
	"support_state" public."support_state" DEFAULT 'supported'::support_state NOT NULL,
	"support_level" public."support_level" NOT NULL,
	supports_refreshes bool DEFAULT false NOT NULL,
	cdk_version varchar(256) NULL,
	last_published timestamptz NULL,
	internal_support_level int8 NOT NULL,
	"language" varchar(256) NULL,
	supports_file_transfer bool DEFAULT false NOT NULL,
	supports_data_activation bool DEFAULT false NOT NULL,
	connector_ipc_options jsonb NULL,
	CONSTRAINT actor_definition_version_actor_definition_id_version_key UNIQUE (actor_definition_id, docker_image_tag),
	CONSTRAINT actor_definition_version_pkey PRIMARY KEY (id)
);


-- public.actor_definition_workspace_grant definition

-- Drop table

-- DROP TABLE public.actor_definition_workspace_grant;

CREATE TABLE public.actor_definition_workspace_grant (
	actor_definition_id uuid NOT NULL,
	workspace_id uuid NULL,
	scope_id uuid NULL,
	"scope_type" public."scope_type" DEFAULT 'workspace'::scope_type NOT NULL,
	CONSTRAINT actor_definition_workspace_gr_actor_definition_id_scope_id__key UNIQUE (actor_definition_id, scope_id, scope_type)
);


-- public.config_template definition

-- Drop table

-- DROP TABLE public.config_template;

CREATE TABLE public.config_template (
	id uuid NOT NULL,
	organization_id uuid NULL,
	actor_definition_id uuid NOT NULL,
	partial_default_config jsonb NOT NULL,
	user_config_spec jsonb NOT NULL,
	tombstone bool DEFAULT false NOT NULL,
	created_at timestamptz DEFAULT CURRENT_TIMESTAMP NOT NULL,
	updated_at timestamptz DEFAULT CURRENT_TIMESTAMP NOT NULL,
	CONSTRAINT config_template_pkey PRIMARY KEY (id)
);


-- public."connection" definition

-- Drop table

-- DROP TABLE public."connection";

CREATE TABLE public."connection" (
	id uuid NOT NULL,
	namespace_definition public."namespace_definition_type" NOT NULL,
	namespace_format varchar(256) NULL,
	prefix varchar(256) NULL,
	source_id uuid NOT NULL,
	destination_id uuid NOT NULL,
	"name" varchar(256) NOT NULL,
	"catalog" jsonb NOT NULL,
	"status" public."status_type" NULL,
	schedule jsonb NULL,
	manual bool NULL,
	resource_requirements jsonb NULL,
	created_at timestamptz DEFAULT CURRENT_TIMESTAMP NOT NULL,
	updated_at timestamptz DEFAULT CURRENT_TIMESTAMP NOT NULL,
	source_catalog_id uuid NULL,
	"schedule_type" public."schedule_type" NULL,
	schedule_data jsonb NULL,
	non_breaking_change_preference public."non_breaking_change_preference_type" DEFAULT 'ignore'::non_breaking_change_preference_type NOT NULL,
	breaking_change bool DEFAULT false NOT NULL,
	field_selection_data jsonb NULL,
	destination_catalog_id uuid NULL,
	CONSTRAINT connection_pkey PRIMARY KEY (id)
);
CREATE INDEX connection_destination_id_idx ON public.connection USING btree (destination_id);
CREATE INDEX connection_source_id_idx ON public.connection USING btree (source_id);
CREATE INDEX connection_status_idx ON public.connection USING btree (status);


-- public.connection_operation definition

-- Drop table

-- DROP TABLE public.connection_operation;

CREATE TABLE public.connection_operation (
	id uuid NOT NULL,
	connection_id uuid NOT NULL,
	operation_id uuid NOT NULL,
	created_at timestamptz DEFAULT CURRENT_TIMESTAMP NOT NULL,
	updated_at timestamptz DEFAULT CURRENT_TIMESTAMP NOT NULL,
	CONSTRAINT connection_operation_pkey PRIMARY KEY (id, connection_id, operation_id)
);
CREATE INDEX connection_operation_connection_id_idx ON public.connection_operation USING btree (connection_id);


-- public.connection_tag definition

-- Drop table

-- DROP TABLE public.connection_tag;

CREATE TABLE public.connection_tag (
	id uuid NOT NULL,
	tag_id uuid NOT NULL,
	connection_id uuid NOT NULL,
	created_at timestamptz DEFAULT CURRENT_TIMESTAMP NOT NULL,
	updated_at timestamptz DEFAULT CURRENT_TIMESTAMP NOT NULL,
	CONSTRAINT connection_tag_pkey PRIMARY KEY (id),
	CONSTRAINT connection_tag_tag_id_connection_id_key UNIQUE (tag_id, connection_id)
);
CREATE INDEX connection_tag_connection_id_idx ON public.connection_tag USING btree (connection_id);


-- public.connection_template definition

-- Drop table

-- DROP TABLE public.connection_template;

CREATE TABLE public.connection_template (
	id uuid NOT NULL,
	organization_id uuid NOT NULL,
	destination_name varchar NOT NULL,
	destination_definition_id uuid NOT NULL,
	destination_config jsonb NOT NULL,
	namespace_definition public."namespace_definition_type" NOT NULL,
	namespace_format varchar NULL,
	prefix varchar NULL,
	"schedule_type" public."schedule_type" NOT NULL,
	schedule_data jsonb NULL,
	resource_requirements jsonb NULL,
	non_breaking_changes_preference public."non_breaking_change_preference_type" NOT NULL,
	tombstone bool DEFAULT false NOT NULL,
	created_at timestamptz DEFAULT CURRENT_TIMESTAMP NOT NULL,
	updated_at timestamptz DEFAULT CURRENT_TIMESTAMP NOT NULL,
	sync_on_create bool DEFAULT true NOT NULL,
	CONSTRAINT connection_template_pkey PRIMARY KEY (id)
);
CREATE INDEX connection_template_organization_id_idx ON public.connection_template USING btree (organization_id);


-- public.connection_timeline_event definition

-- Drop table

-- DROP TABLE public.connection_timeline_event;

CREATE TABLE public.connection_timeline_event (
	id uuid NOT NULL,
	connection_id uuid NOT NULL,
	user_id uuid NULL,
	event_type varchar NOT NULL,
	summary jsonb NULL,
	created_at timestamptz NOT NULL,
	job_id int8 NULL,
	CONSTRAINT connection_timeline_event_pkey PRIMARY KEY (id)
);
CREATE INDEX idx_connection_timeline_connection_id ON public.connection_timeline_event USING btree (connection_id, created_at DESC, event_type);
CREATE INDEX idx_connection_timeline_event_job_id ON public.connection_timeline_event USING btree (job_id) WHERE (job_id IS NOT NULL);


-- public.connector_builder_project definition

-- Drop table

-- DROP TABLE public.connector_builder_project;

CREATE TABLE public.connector_builder_project (
	id uuid NOT NULL,
	workspace_id uuid NOT NULL,
	"name" varchar(256) NOT NULL,
	manifest_draft jsonb NULL,
	actor_definition_id uuid NULL,
	tombstone bool DEFAULT false NOT NULL,
	created_at timestamptz DEFAULT CURRENT_TIMESTAMP NOT NULL,
	updated_at timestamptz DEFAULT CURRENT_TIMESTAMP NOT NULL,
	testing_values jsonb NULL,
	base_actor_definition_version_id uuid NULL,
	contribution_pull_request_url varchar(256) NULL,
	contribution_actor_definition_id uuid NULL,
	components_file_content text NULL,
	CONSTRAINT connector_builder_project_pkey PRIMARY KEY (id)
);
CREATE INDEX connector_builder_project_workspace_idx ON public.connector_builder_project USING btree (workspace_id);


-- public.connector_rollout definition

-- Drop table

-- DROP TABLE public.connector_rollout;

CREATE TABLE public.connector_rollout (
	id uuid NOT NULL,
	actor_definition_id uuid NOT NULL,
	release_candidate_version_id uuid NOT NULL,
	initial_version_id uuid NULL,
	state varchar(32) NOT NULL,
	initial_rollout_pct int4 NULL,
	current_target_rollout_pct int4 NULL,
	final_target_rollout_pct int4 NULL,
	has_breaking_changes bool NOT NULL,
	max_step_wait_time_mins int4 NULL,
	updated_by uuid NULL,
	created_at timestamp DEFAULT CURRENT_TIMESTAMP NOT NULL,
	updated_at timestamp DEFAULT CURRENT_TIMESTAMP NOT NULL,
	completed_at timestamp NULL,
	expires_at timestamp NULL,
	error_msg varchar(1024) NULL,
	failed_reason varchar(1024) NULL,
	rollout_strategy varchar(256) NULL,
	workflow_run_id varchar(64) NULL,
	paused_reason varchar(1024) NULL,
	filters jsonb NULL,
	tag varchar(256) NULL,
	CONSTRAINT pk_connector_rollout PRIMARY KEY (id)
);
CREATE UNIQUE INDEX actor_definition_id_state_tag_unique_idx ON public.connector_rollout USING btree (actor_definition_id, tag) WHERE ((state)::text = ANY ((ARRAY['initialized'::character varying, 'in_progress'::character varying, 'paused'::character varying, 'workflow_started'::character varying, 'finalizing'::character varying, 'errored'::character varying])::text[]));


-- public.notification_configuration definition

-- Drop table

-- DROP TABLE public.notification_configuration;

CREATE TABLE public.notification_configuration (
	id uuid NOT NULL,
	enabled bool NOT NULL,
	"notification_type" public."notification_type" NOT NULL,
	connection_id uuid NOT NULL,
	created_at timestamptz DEFAULT CURRENT_TIMESTAMP NOT NULL,
	updated_at timestamptz DEFAULT CURRENT_TIMESTAMP NOT NULL,
	CONSTRAINT notification_configuration_pkey PRIMARY KEY (id)
);


-- public.partial_user_config definition

-- Drop table

-- DROP TABLE public.partial_user_config;

CREATE TABLE public.partial_user_config (
	id uuid NOT NULL,
	workspace_id uuid NOT NULL,
	config_template_id uuid NULL,
	tombstone bool DEFAULT false NOT NULL,
	created_at timestamptz DEFAULT CURRENT_TIMESTAMP NOT NULL,
	updated_at timestamptz DEFAULT CURRENT_TIMESTAMP NOT NULL,
	actor_id uuid NULL,
	CONSTRAINT partial_user_config_pkey PRIMARY KEY (id)
);


-- public.schema_management definition

-- Drop table

-- DROP TABLE public.schema_management;

CREATE TABLE public.schema_management (
	id uuid NOT NULL,
	connection_id uuid NOT NULL,
	created_at timestamptz DEFAULT CURRENT_TIMESTAMP NOT NULL,
	updated_at timestamptz DEFAULT CURRENT_TIMESTAMP NOT NULL,
	"auto_propagation_status" public."auto_propagation_status" DEFAULT 'ignore'::auto_propagation_status NOT NULL,
	"backfill_preference" public."backfill_preference" DEFAULT 'disabled'::backfill_preference NOT NULL,
	CONSTRAINT schema_management_pkey PRIMARY KEY (id)
);
CREATE INDEX connection_idx ON public.schema_management USING btree (connection_id);


-- public.state definition

-- Drop table

-- DROP TABLE public.state;

CREATE TABLE public.state (
	id uuid NOT NULL,
	connection_id uuid NOT NULL,
	state jsonb NULL,
	created_at timestamptz DEFAULT CURRENT_TIMESTAMP NOT NULL,
	updated_at timestamptz DEFAULT CURRENT_TIMESTAMP NOT NULL,
	stream_name text NULL,
	"namespace" text NULL,
	"type" public."state_type" DEFAULT 'LEGACY'::state_type NOT NULL,
	CONSTRAINT state__connection_id__stream_name__namespace__uq UNIQUE (connection_id, stream_name, namespace),
	CONSTRAINT state_pkey PRIMARY KEY (id, connection_id)
);


-- public.stream_generation definition

-- Drop table

-- DROP TABLE public.stream_generation;

CREATE TABLE public.stream_generation (
	id uuid NOT NULL,
	connection_id uuid NOT NULL,
	stream_name varchar NOT NULL,
	stream_namespace varchar NULL,
	generation_id int8 NOT NULL,
	start_job_id int8 NOT NULL,
	created_at timestamptz DEFAULT CURRENT_TIMESTAMP NOT NULL,
	updated_at timestamptz DEFAULT CURRENT_TIMESTAMP NOT NULL,
	CONSTRAINT stream_generation_pkey PRIMARY KEY (id)
);
CREATE INDEX stream_generation_connection_id_stream_name_generation_id_idx ON public.stream_generation USING btree (connection_id, stream_name, generation_id DESC);
CREATE INDEX stream_generation_connection_id_stream_name_stream_namespac_idx ON public.stream_generation USING btree (connection_id, stream_name, stream_namespace, generation_id DESC);


-- public.stream_refreshes definition

-- Drop table

-- DROP TABLE public.stream_refreshes;

CREATE TABLE public.stream_refreshes (
	id uuid NOT NULL,
	connection_id uuid NOT NULL,
	stream_name varchar NOT NULL,
	stream_namespace varchar NULL,
	created_at timestamptz DEFAULT CURRENT_TIMESTAMP NOT NULL,
	"refresh_type" public."refresh_type" NOT NULL,
	CONSTRAINT stream_refreshes_pkey PRIMARY KEY (id)
);
CREATE INDEX stream_refreshes_connection_id_idx ON public.stream_refreshes USING btree (connection_id);
CREATE INDEX stream_refreshes_connection_id_stream_name_idx ON public.stream_refreshes USING btree (connection_id, stream_name);
CREATE INDEX stream_refreshes_connection_id_stream_name_stream_namespace_idx ON public.stream_refreshes USING btree (connection_id, stream_name, stream_namespace);


-- public.actor foreign keys

ALTER TABLE public.actor ADD CONSTRAINT actor_actor_definition_id_fkey FOREIGN KEY (actor_definition_id) REFERENCES public.actor_definition(id) ON DELETE CASCADE;
ALTER TABLE public.actor ADD CONSTRAINT actor_workspace_id_fkey FOREIGN KEY (workspace_id) REFERENCES public.workspace(id) ON DELETE CASCADE;


-- public.actor_catalog_fetch_event foreign keys

ALTER TABLE public.actor_catalog_fetch_event ADD CONSTRAINT actor_catalog_fetch_event_actor_catalog_id_fkey FOREIGN KEY (actor_catalog_id) REFERENCES public.actor_catalog(id) ON DELETE CASCADE;
ALTER TABLE public.actor_catalog_fetch_event ADD CONSTRAINT actor_catalog_fetch_event_actor_id_fkey FOREIGN KEY (actor_id) REFERENCES public.actor(id) ON DELETE CASCADE;


-- public.actor_definition foreign keys

ALTER TABLE public.actor_definition ADD CONSTRAINT actor_definition_default_version_id_fkey FOREIGN KEY (default_version_id) REFERENCES public.actor_definition_version(id) ON DELETE RESTRICT;


-- public.actor_definition_breaking_change foreign keys

ALTER TABLE public.actor_definition_breaking_change ADD CONSTRAINT actor_definition_breaking_change_actor_definition_id_fkey FOREIGN KEY (actor_definition_id) REFERENCES public.actor_definition(id) ON DELETE CASCADE;


-- public.actor_definition_config_injection foreign keys

ALTER TABLE public.actor_definition_config_injection ADD CONSTRAINT actor_definition_config_injection_actor_definition_id_fkey FOREIGN KEY (actor_definition_id) REFERENCES public.actor_definition(id) ON DELETE CASCADE;


-- public.actor_definition_version foreign keys

ALTER TABLE public.actor_definition_version ADD CONSTRAINT actor_definition_version_actor_definition_id_fkey FOREIGN KEY (actor_definition_id) REFERENCES public.actor_definition(id) ON DELETE CASCADE;


-- public.actor_definition_workspace_grant foreign keys

ALTER TABLE public.actor_definition_workspace_grant ADD CONSTRAINT actor_definition_workspace_grant_actor_definition_id_fkey FOREIGN KEY (actor_definition_id) REFERENCES public.actor_definition(id) ON DELETE CASCADE;


-- public.config_template foreign keys

ALTER TABLE public.config_template ADD CONSTRAINT config_template_actor_definition_id_fkey FOREIGN KEY (actor_definition_id) REFERENCES public.actor_definition(id) ON DELETE CASCADE;
ALTER TABLE public.config_template ADD CONSTRAINT config_template_organization_id_fkey FOREIGN KEY (organization_id) REFERENCES public.organization(id) ON DELETE CASCADE;


-- public."connection" foreign keys

ALTER TABLE public."connection" ADD CONSTRAINT connection_actor_catalog_id_fk FOREIGN KEY (source_catalog_id) REFERENCES public.actor_catalog(id) ON DELETE CASCADE;
ALTER TABLE public."connection" ADD CONSTRAINT connection_destination_catalog_id_fkey FOREIGN KEY (destination_catalog_id) REFERENCES public.actor_catalog(id) ON DELETE CASCADE;
ALTER TABLE public."connection" ADD CONSTRAINT connection_destination_id_fkey FOREIGN KEY (destination_id) REFERENCES public.actor(id) ON DELETE CASCADE;
ALTER TABLE public."connection" ADD CONSTRAINT connection_source_id_fkey FOREIGN KEY (source_id) REFERENCES public.actor(id) ON DELETE CASCADE;


-- public.connection_operation foreign keys

ALTER TABLE public.connection_operation ADD CONSTRAINT connection_operation_connection_id_fkey FOREIGN KEY (connection_id) REFERENCES public."connection"(id) ON DELETE CASCADE;
ALTER TABLE public.connection_operation ADD CONSTRAINT connection_operation_operation_id_fkey FOREIGN KEY (operation_id) REFERENCES public.operation(id) ON DELETE CASCADE;


-- public.connection_tag foreign keys

ALTER TABLE public.connection_tag ADD CONSTRAINT connection_tag_connection_id_fkey FOREIGN KEY (connection_id) REFERENCES public."connection"(id) ON DELETE CASCADE;
ALTER TABLE public.connection_tag ADD CONSTRAINT connection_tag_tag_id_fkey FOREIGN KEY (tag_id) REFERENCES public.tag(id) ON DELETE CASCADE;


-- public.connection_template foreign keys

ALTER TABLE public.connection_template ADD CONSTRAINT connection_template_destination_definition_id_fkey FOREIGN KEY (destination_definition_id) REFERENCES public.actor_definition(id) ON DELETE CASCADE;
ALTER TABLE public.connection_template ADD CONSTRAINT connection_template_organization_id_fkey FOREIGN KEY (organization_id) REFERENCES public.organization(id) ON DELETE CASCADE;


-- public.connection_timeline_event foreign keys

ALTER TABLE public.connection_timeline_event ADD CONSTRAINT connection_timeline_event_connection_id_fkey FOREIGN KEY (connection_id) REFERENCES public."connection"(id) ON DELETE CASCADE;
ALTER TABLE public.connection_timeline_event ADD CONSTRAINT connection_timeline_event_user_id_fkey FOREIGN KEY (user_id) REFERENCES public."user"(id) ON DELETE SET NULL;


-- public.connector_builder_project foreign keys

ALTER TABLE public.connector_builder_project ADD CONSTRAINT connector_builder_project_base_adv_id_fkey FOREIGN KEY (base_actor_definition_version_id) REFERENCES public.actor_definition_version(id) ON DELETE RESTRICT;


-- public.connector_rollout foreign keys

ALTER TABLE public.connector_rollout ADD CONSTRAINT fk_actor_definition_id FOREIGN KEY (actor_definition_id) REFERENCES public.actor_definition(id);
ALTER TABLE public.connector_rollout ADD CONSTRAINT fk_initial_version_id FOREIGN KEY (initial_version_id) REFERENCES public.actor_definition_version(id);
ALTER TABLE public.connector_rollout ADD CONSTRAINT fk_release_candidate_version_id FOREIGN KEY (release_candidate_version_id) REFERENCES public.actor_definition_version(id);
ALTER TABLE public.connector_rollout ADD CONSTRAINT fk_updated_by FOREIGN KEY (updated_by) REFERENCES public."user"(id);


-- public.notification_configuration foreign keys

ALTER TABLE public.notification_configuration ADD CONSTRAINT notification_configuration_connection_id_fkey FOREIGN KEY (connection_id) REFERENCES public."connection"(id) ON DELETE CASCADE;


-- public.partial_user_config foreign keys

ALTER TABLE public.partial_user_config ADD CONSTRAINT partial_user_config_actor_id_fkey FOREIGN KEY (actor_id) REFERENCES public.actor(id) ON DELETE CASCADE;
ALTER TABLE public.partial_user_config ADD CONSTRAINT partial_user_config_template_id_fkey FOREIGN KEY (config_template_id) REFERENCES public.config_template(id) ON DELETE CASCADE;
ALTER TABLE public.partial_user_config ADD CONSTRAINT partial_user_config_workspace_id_fkey FOREIGN KEY (workspace_id) REFERENCES public.workspace(id) ON DELETE CASCADE;


-- public.schema_management foreign keys

ALTER TABLE public.schema_management ADD CONSTRAINT schema_management_connection_id_fkey FOREIGN KEY (connection_id) REFERENCES public."connection"(id) ON DELETE CASCADE;


-- public.state foreign keys

ALTER TABLE public.state ADD CONSTRAINT state_connection_id_fkey FOREIGN KEY (connection_id) REFERENCES public."connection"(id) ON DELETE CASCADE;


-- public.stream_generation foreign keys

ALTER TABLE public.stream_generation ADD CONSTRAINT stream_generation_connection_id_fkey FOREIGN KEY (connection_id) REFERENCES public."connection"(id) ON DELETE CASCADE;


-- public.stream_refreshes foreign keys

ALTER TABLE public.stream_refreshes ADD CONSTRAINT stream_refreshes_connection_id_fkey FOREIGN KEY (connection_id) REFERENCES public."connection"(id) ON DELETE CASCADE;