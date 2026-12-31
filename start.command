#!/bin/zsh
set -eu
cd "$(dirname "$0")"
umask 077
if [[ -f .local/env && -x .local/mysql/bin/mysqld ]]; then
  source .local/env
  # 仅替换工作区 .local/env 的历史默认值。显式指定的其他旧库由启动检查拒绝。
  if [[ "$DB_NAME" == xianghe_v02 ]]; then export DB_NAME=xianghe_v05; fi
  if [[ "$APP_PORT" == 18083 ]]; then unset APP_PORT; fi
  if [[ "${SERVER_SERVLET_SESSION_COOKIE_NAME:-}" == XHSESSION02 ]]; then unset SERVER_SERVLET_SESSION_COOKIE_NAME; fi
  if [[ "${XH_DEMO_USERS:-}" == "$PWD/.local/users.properties" ]]; then unset XH_DEMO_USERS; fi
  if ! mysqladmin --defaults-file="$TOOLS/conn.cnf" ping --silent >/dev/null 2>&1; then
    mysqld --defaults-file="$TOOLS/mysql.cnf" --daemonize
  fi
fi
if [[ -z "${XH_DEMO_USERS:-}" && ! -e .local/v05/users.properties ]]; then
  java -Dfile.encoding=UTF-8 tools/CreateDemo.java
fi
exec java -Dfile.encoding=UTF-8 tools/Start.java
