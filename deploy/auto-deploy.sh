#!/usr/bin/env bash
set -Eeuo pipefail

cd /opt/teaching-platform

expected_sha="${1:-}"
if [[ -n "$expected_sha" ]]; then
  [[ "$expected_sha" =~ ^[0-9a-f]{40}$ ]] || {
    echo "Invalid deployment commit SHA" >&2
    exit 2
  }
  git merge-base --is-ancestor "$expected_sha" HEAD || {
    echo "Server checkout does not contain the requested commit $expected_sha" >&2
    exit 2
  }
fi

compose=(docker compose -p teaching-platform -f compose.prod.yml)

db_query() {
  "${compose[@]}" exec -T mysql sh -c \
    'MYSQL_PWD="$MYSQL_ROOT_PASSWORD" exec mysql --batch --skip-column-names -uroot teaching -e "$1"' \
    sh "$1"
}

db_stdin() {
  "${compose[@]}" exec -T mysql sh -c \
    'MYSQL_PWD="$MYSQL_ROOT_PASSWORD" exec mysql -uroot teaching'
}

db_stdin <<'SQL'
CREATE TABLE IF NOT EXISTS platform_schema_migrations (
    version VARCHAR(255) PRIMARY KEY,
    applied_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
SQL

migration_baseline_exists() {
  local relative_path="$1"
  local count

  case "$relative_path" in
    core/V001__identity.sql)
      count="$(db_query "SELECT COUNT(*) FROM information_schema.tables WHERE table_schema = 'teaching' AND table_name IN ('sys_org','sys_user','sys_role','sys_user_role','sys_audit_log')")"
      [[ "$count" == "5" ]]
      ;;
    core/V002__management.sql)
      count="$(db_query "SELECT COUNT(*) FROM information_schema.tables WHERE table_schema = 'teaching' AND table_name = 'sys_file'")"
      [[ "$count" == "1" ]] || return 1
      count="$(db_query "SELECT COUNT(*) FROM information_schema.columns WHERE table_schema = 'teaching' AND table_name = 'sys_user' AND column_name = 'school_status'")"
      [[ "$count" == "1" ]]
      ;;
    modules/practice/V003__practice.sql)
      count="$(db_query "SELECT COUNT(*) FROM information_schema.tables WHERE table_schema = 'teaching' AND table_name = 'practice_project'")"
      [[ "$count" == "1" ]]
      ;;
    modules/course/V004__course.sql)
      count="$(db_query "SELECT COUNT(*) FROM information_schema.tables WHERE table_schema = 'teaching' AND table_name = 'course'")"
      [[ "$count" == "1" ]]
      ;;
    modules/course/V005__withdrawal.sql)
      count="$(db_query "SELECT COUNT(*) FROM information_schema.columns WHERE table_schema = 'teaching' AND ((table_name = 'course_attempt' AND column_name IN ('withdrawn_at','withdrawn_by','withdraw_reason')) OR (table_name = 'course_award' AND column_name IN ('revoked_at','valid_enrollment')))")"
      [[ "$count" == "5" ]] || return 1
      count="$(db_query "SELECT COUNT(DISTINCT index_name) FROM information_schema.statistics WHERE table_schema = 'teaching' AND table_name = 'course_award' AND index_name IN ('idx_award_history','uq_course_valid_award')")"
      [[ "$count" == "2" ]]
      ;;
    core/V006__registration.sql)
      count="$(db_query "SELECT COUNT(*) FROM information_schema.tables WHERE table_schema = 'teaching' AND table_name = 'sys_registration_invite'")"
      [[ "$count" == "1" ]]
      ;;
    core/V010__audit_scope.sql)
      count="$(db_query "SELECT COUNT(*) FROM information_schema.columns WHERE table_schema = 'teaching' AND table_name = 'sys_audit_log' AND column_name = 'scope_org_id'")"
      [[ "$count" == "1" ]] || return 1
      db_query "UPDATE sys_audit_log l JOIN sys_user u ON u.id=l.actor_user_id SET l.scope_org_id=u.org_id WHERE l.scope_org_id IS NULL"
      ;;
    modules/practice/V008__project_scope.sql)
      count="$(db_query "SELECT COUNT(*) FROM information_schema.columns WHERE table_schema = 'teaching' AND table_name = 'practice_project' AND column_name = 'scope_org_id'")"
      [[ "$count" == "1" ]]
      ;;
    modules/practice/V009__participant_org.sql)
      count="$(db_query "SELECT COUNT(*) FROM information_schema.columns WHERE table_schema = 'teaching' AND table_name = 'practice_participant' AND column_name = 'student_org_id'")"
      [[ "$count" == "1" ]]
      ;;
    modules/course/V007__lesson_material.sql)
      count="$(db_query "SELECT COUNT(*) FROM information_schema.columns WHERE table_schema = 'teaching' AND table_name = 'course_lesson' AND column_name = 'material_url'")"
      [[ "$count" == "1" ]]
      ;;
    modules/practice/V011__external_hours.sql)
      count="$(db_query "SELECT COUNT(*) FROM information_schema.tables WHERE table_schema = 'teaching' AND table_name IN ('practice_import_batch','practice_external_hours','practice_import_row')")"
      [[ "$count" == "3" ]]
      ;;
    modules/course/V012__question_bank.sql)
      count="$(db_query "SELECT COUNT(*) FROM information_schema.tables WHERE table_schema = 'teaching' AND table_name = 'course_question_bank'")"
      [[ "$count" == "1" ]]
      ;;
    core/V011__notifications.sql)
      count="$(db_query "SELECT COUNT(*) FROM information_schema.tables WHERE table_schema = 'teaching' AND table_name = 'sys_notification'")"
      [[ "$count" == "1" ]]
      ;;
    modules/resource/V013__teaching_resources.sql)
      count="$(db_query "SELECT COUNT(*) FROM information_schema.tables WHERE table_schema = 'teaching' AND table_name IN ('teaching_resource','teaching_resource_review','resource_favorite','resource_feedback','resource_usage_log','teaching_resource_course_link')")"
      [[ "$count" == "6" ]]
      ;;
    *)
      return 1
      ;;
  esac
}

backup_done=0
apply_migration() {
  local file="$1"
  local relative_path="${file#backend/src/main/resources/db/}"
  local count

  [[ "$relative_path" =~ ^[A-Za-z0-9_./-]+$ ]] || {
    echo "Unexpected migration path: $relative_path" >&2
    exit 2
  }

  count="$(db_query "SELECT COUNT(*) FROM platform_schema_migrations WHERE version = '$relative_path'")"
  if [[ "$count" == "1" ]]; then
    echo "Already recorded: $relative_path"
    return
  fi

  if migration_baseline_exists "$relative_path"; then
    db_query "INSERT INTO platform_schema_migrations (version) VALUES ('$relative_path')"
    echo "Existing schema recorded: $relative_path"
    return
  fi

  if [[ "$backup_done" == "0" ]]; then
    umask 077
    local backup_dir="/var/backups/teaching-platform"
    mkdir -p "$backup_dir"
    local backup="$backup_dir/teaching-before-migration-$(date +%Y%m%d-%H%M%S).sql"
    "${compose[@]}" exec -T mysql sh -c \
      'MYSQL_PWD="$MYSQL_ROOT_PASSWORD" exec mysqldump --single-transaction -uroot teaching' \
      > "$backup"
    test -s "$backup"
    echo "Database backup saved: $backup"
    backup_done=1
  fi

  echo "Applying migration: $relative_path"
  db_stdin < "$file"
  db_query "INSERT INTO platform_schema_migrations (version) VALUES ('$relative_path')"
}

mapfile -t migrations < <(
  find backend/src/main/resources/db -type f -name 'V*.sql' -printf '%f\t%p\n' \
    | sort -V \
    | cut -f2-
)
for migration in "${migrations[@]}"; do
  apply_migration "$migration"
done

COMPOSE_PARALLEL_LIMIT=1 "${compose[@]}" up -d --build backend frontend

ready=0
for _ in $(seq 1 90); do
  response="$(curl -fsS http://127.0.0.1/api/system/health 2>/dev/null || true)"
  if [[ "$response" == *'"database":"UP"'* ]]; then
    printf '%s\n' "$response"
    ready=1
    break
  fi
  sleep 2
done

if [[ "$ready" != "1" ]]; then
  "${compose[@]}" ps
  "${compose[@]}" logs --tail=80 backend frontend
  exit 1
fi

"${compose[@]}" ps
echo "Deployed commit: $(git rev-parse --short HEAD)"
