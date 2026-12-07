CREATE SCHEMA IF NOT EXISTS crm;
CREATE TABLE crm.studio (
  id uuid PRIMARY KEY,
  name varchar(80) NOT NULL,
  timezone varchar(40) NOT NULL DEFAULT 'Asia/Shanghai',
  created_at timestamptz NOT NULL DEFAULT now()
);
CREATE TABLE crm.studio_access (
  token_hash char(64) PRIMARY KEY,
  studio_id uuid NOT NULL REFERENCES crm.studio(id),
  enabled boolean NOT NULL DEFAULT true
);
CREATE TABLE crm.contact (
  id uuid PRIMARY KEY,
  studio_id uuid NOT NULL REFERENCES crm.studio(id),
  display_name varchar(32) NOT NULL CHECK(length(trim(display_name)) > 0),
  service varchar(30) NOT NULL CHECK(service IN ('UNKNOWN','WEDDING_PLANNING','WEDDING_DRESS','WEDDING_PHOTOGRAPHY','WEDDING_MAKEUP')),
  status varchar(30) NOT NULL CHECK(status IN ('PENDING_DISCUSSION','PENDING_REPLY','PENDING_DEAL','WON','CLOSED')),
  source varchar(30) NOT NULL CHECK(source IN ('UNKNOWN','XIAOHONGSHU','DOUYIN','KUAISHOU','WECHAT_CHANNELS','REFERRAL','OTHER')),
  budget_amount numeric(14,2) CHECK(budget_amount >= 0),
  notes text NOT NULL DEFAULT '' CHECK(length(notes) <= 10000),
  needs_follow_up boolean NOT NULL DEFAULT false,
  next_follow_up_date date,
  version bigint NOT NULL DEFAULT 1 CHECK(version > 0),
  created_at timestamptz NOT NULL DEFAULT now(),
  updated_at timestamptz NOT NULL DEFAULT now(),
  UNIQUE(studio_id,id),
  CHECK ((needs_follow_up AND next_follow_up_date IS NOT NULL) OR (NOT needs_follow_up AND next_follow_up_date IS NULL))
);
CREATE INDEX contact_updated_idx ON crm.contact(studio_id,updated_at DESC,id DESC);
CREATE INDEX contact_due_idx ON crm.contact(studio_id,next_follow_up_date,id)
  WHERE needs_follow_up AND status NOT IN ('WON','CLOSED');
CREATE TABLE crm.follow_up_plan (
  id uuid PRIMARY KEY,
  studio_id uuid NOT NULL REFERENCES crm.studio(id),
  contact_id uuid,
  contact_version bigint,
  brief text NOT NULL,
  style varchar(30) NOT NULL,
  custom_style varchar(60),
  output jsonb NOT NULL,
  model varchar(100) NOT NULL,
  created_at timestamptz NOT NULL DEFAULT now(),
  UNIQUE(studio_id,id),
  FOREIGN KEY(studio_id,contact_id) REFERENCES crm.contact(studio_id,id),
  CHECK ((contact_id IS NULL AND contact_version IS NULL) OR (contact_id IS NOT NULL AND contact_version > 0))
);
CREATE TABLE crm.follow_up_log (
  id uuid PRIMARY KEY,
  studio_id uuid NOT NULL,
  contact_id uuid NOT NULL,
  occurred_at timestamptz NOT NULL,
  result text NOT NULL CHECK(length(trim(result)) BETWEEN 1 AND 10000),
  status varchar(30) NOT NULL CHECK(status IN ('PENDING_DISCUSSION','PENDING_REPLY','PENDING_DEAL','WON','CLOSED')),
  needs_follow_up boolean NOT NULL,
  next_follow_up_date date,
  plan_id uuid,
  confirmed_at timestamptz NOT NULL DEFAULT now(),
  FOREIGN KEY(studio_id,contact_id) REFERENCES crm.contact(studio_id,id),
  FOREIGN KEY(studio_id,plan_id) REFERENCES crm.follow_up_plan(studio_id,id),
  CHECK ((needs_follow_up AND next_follow_up_date IS NOT NULL) OR (NOT needs_follow_up AND next_follow_up_date IS NULL))
);
CREATE INDEX follow_log_idx ON crm.follow_up_log(studio_id,contact_id,occurred_at DESC,id DESC);
CREATE TABLE crm.business_event (
  sequence bigserial PRIMARY KEY,
  event_id uuid NOT NULL UNIQUE,
  studio_id uuid NOT NULL,
  contact_id uuid NOT NULL,
  type varchar(40) NOT NULL,
  occurred_at timestamptz NOT NULL DEFAULT now(),
  version bigint NOT NULL,
  payload jsonb NOT NULL,
  FOREIGN KEY(studio_id,contact_id) REFERENCES crm.contact(studio_id,id)
);
CREATE INDEX events_studio_idx ON crm.business_event(studio_id,sequence);
CREATE TABLE crm.command_receipt (
  studio_id uuid NOT NULL REFERENCES crm.studio(id),
  command_key uuid NOT NULL,
  request_hash char(64) NOT NULL,
  http_status int NOT NULL,
  response jsonb NOT NULL,
  created_at timestamptz NOT NULL DEFAULT now(),
  PRIMARY KEY(studio_id,command_key)
);
