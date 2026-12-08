#!/usr/bin/env bash
set -euo pipefail

create_isolated_db() {
  local db_name="$1"
  local db_user="$2"
  local db_pass="$3"

  psql -v ON_ERROR_STOP=1 --username "$POSTGRES_USER" --dbname "$POSTGRES_DB" \
    -v db_name="$db_name" -v db_user="$db_user" -v db_pass="$db_pass" <<-'EOSQL'
    CREATE ROLE :"db_user" WITH LOGIN PASSWORD :'db_pass';
    CREATE DATABASE :"db_name" OWNER :"db_user";
    REVOKE ALL ON DATABASE :"db_name" FROM PUBLIC;
    GRANT ALL PRIVILEGES ON DATABASE :"db_name" TO :"db_user";
EOSQL

  psql -v ON_ERROR_STOP=1 --username "$POSTGRES_USER" --dbname "$db_name" \
    -v db_user="$db_user" <<-'EOSQL'
    REVOKE ALL ON SCHEMA public FROM PUBLIC;
    GRANT USAGE, CREATE ON SCHEMA public TO :"db_user";
    ALTER DEFAULT PRIVILEGES FOR ROLE :"db_user" IN SCHEMA public
      GRANT ALL ON TABLES TO :"db_user";
    ALTER DEFAULT PRIVILEGES FOR ROLE :"db_user" IN SCHEMA public
      GRANT ALL ON SEQUENCES TO :"db_user";
EOSQL
}

psql -v ON_ERROR_STOP=1 --username "$POSTGRES_USER" --dbname "$POSTGRES_DB" <<-'EOSQL'
  REVOKE ALL ON DATABASE postgres FROM PUBLIC;
EOSQL

create_isolated_db "$IAM_DB_NAME" "$IAM_DB_USER" "$IAM_DB_PASSWORD"
create_isolated_db "$ACADEMIC_DB_NAME" "$ACADEMIC_DB_USER" "$ACADEMIC_DB_PASSWORD"
create_isolated_db "$GAMIFICATION_DB_NAME" "$GAMIFICATION_DB_USER" "$GAMIFICATION_DB_PASSWORD"
create_isolated_db "$AI_DB_NAME" "$AI_DB_USER" "$AI_DB_PASSWORD"
create_isolated_db "$ENGAGEMENT_DB_NAME" "$ENGAGEMENT_DB_USER" "$ENGAGEMENT_DB_PASSWORD"
create_isolated_db "$SURVEYS_ANON_DB_NAME" "$SURVEYS_ANON_DB_USER" "$SURVEYS_ANON_DB_PASSWORD"

psql -v ON_ERROR_STOP=1 --username "$POSTGRES_USER" --dbname "$AI_DB_NAME" <<-'EOSQL'
  CREATE EXTENSION IF NOT EXISTS vector;
EOSQL
