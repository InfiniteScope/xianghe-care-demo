#!/bin/zsh
set -eu
cd "$(dirname "$0")"
umask 077
if [[ -f .local/env && -x .local/mysql/bin/mysqld ]]; then
  source .local/env
  # 工作区的历史配置仍指向 0.2.0，旧库留作回退。
  if [[ "$DB_NAME" == xianghe_v02 ]]; then
    export DB_NAME=xianghe_v03 APP_PORT=18085 SERVER_SERVLET_SESSION_COOKIE_NAME=XHV03DEV
    export XH_DEMO_EXTRA="$TOOLS/v03/sample-users.properties"
  fi
  if ! mysqladmin --defaults-file="$TOOLS/conn.cnf" ping --silent >/dev/null 2>&1; then
    mysqld --defaults-file="$TOOLS/mysql.cnf" --daemonize
  fi
fi
if [[ ! -e .local/users.properties ]]; then
  java -Dfile.encoding=UTF-8 tools/CreateDemo.java
fi
exec java -Dfile.encoding=UTF-8 tools/Start.java
