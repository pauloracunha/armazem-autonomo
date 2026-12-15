#!/bin/sh
# Um pg_dump por dia em /backups (formato custom: restaure com pg_restore). Apaga os mais velhos que
# BACKUP_KEEP_DAYS. O primeiro sai logo que o serviço sobe.
set -eu
while true; do
  file="/backups/armazem-$(date -u +%Y%m%d-%H%M%S).dump"
  if pg_dump --format=custom --file="$file.tmp"; then
    mv "$file.tmp" "$file"
    echo "backup: $file"
  else
    rm -f "$file.tmp"
    echo "backup: FALHOU" >&2
  fi
  find /backups -name 'armazem-*.dump' -mtime "+${BACKUP_KEEP_DAYS}" -delete
  sleep 86400
done
