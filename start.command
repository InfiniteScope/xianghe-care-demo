#!/bin/zsh
set -eu
cd "$(dirname "$0")"
umask 077
if [[ -f .local/env && -x .local/mysql/bin/mysqld ]]; then
  source .local/env
  if ! mysqladmin --defaults-file="$TOOLS/conn.cnf" ping --silent >/dev/null 2>&1; then
    mysqld --defaults-file="$TOOLS/mysql.cnf" --daemonize
  fi
fi
if [[ ! -e .local/users.properties ]]; then
  java -Dfile.encoding=UTF-8 tools/CreateDemo.java
fi
exec java -Dfile.encoding=UTF-8 tools/Start.java
