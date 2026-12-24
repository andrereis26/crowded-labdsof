#!/bin/sh
# Starts RabbitMQ with one user per backend service, each allowed only its own
# exchanges and queues, so a service authenticates as itself and cannot act as
# another (ADR 0022). Run as the rabbitmq image's entrypoint; it writes the
# definitions RabbitMQ imports at every boot, then starts the broker.
#
# Environment:
#   RABBITMQ_USERNAME  the broker's administrator, for operators only
# Secret files in /run/secrets, one password each:
#   rabbitmq_password                the administrator's
#   core_rabbitmq_password           crowded_core's
#   jobs_rabbitmq_password           crowded_jobs's
#   notifications_rabbitmq_password  crowded_notifications's
#   metrics_password                 prometheus's, which may only read metrics

set -eu

: "${RABBITMQ_USERNAME:?RABBITMQ_USERNAME is required}"
SECRETS=/run/secrets
DEFINITIONS=/etc/rabbitmq/definitions.json
CONF=/etc/rabbitmq/conf.d/30-crowded.conf

# A JSON string's content: backslashes and quotes escaped.
json_escape() { sed 's/[\\"]/\\&/g'; }

# user <name> <password file> <tags>
user() {
  [ -s "${SECRETS}/$2" ] || {
    echo "start.sh: ${SECRETS}/$2 is missing or empty" >&2
    exit 1
  }
  printf '    {"name": "%s", "password": "%s", "tags": [%s]}' \
    "$(printf '%s' "$1" | json_escape)" "$(json_escape <"${SECRETS}/$2")" "$3"
}

umask 077
{
  printf '{\n  "vhosts": [{"name": "/"}],\n  "users": [\n'
  user "${RABBITMQ_USERNAME}" rabbitmq_password '"administrator"'
  printf ',\n'
  user crowded_core core_rabbitmq_password ''
  printf ',\n'
  user crowded_jobs jobs_rabbitmq_password ''
  printf ',\n'
  user crowded_notifications notifications_rabbitmq_password ''
  printf ',\n'
  user prometheus metrics_password '"monitoring"'
  printf '\n  ],\n  "permissions": [\n'
  printf '    {"user": "%s", "vhost": "/", "configure": ".*", "write": ".*", "read": ".*"},\n' \
    "$(printf '%s' "${RABBITMQ_USERNAME}" | json_escape)"
  # Declaring a queue needs configure on it; binding it, write on the queue and
  # read on the exchange; its dead-letter exchange (the default one), write.
  # Core and Jobs publish to crowded.events and consume their queues;
  # Notifications only consumes.
  cat <<'JSON'
    {"user": "crowded_core", "vhost": "/",
     "configure": "^(crowded[.]events|core([.]reports)?([.]dlq)?)$",
     "write": "^(crowded[.]events|core([.]reports)?|amq[.]default)$",
     "read": "^(crowded[.]events|core([.]reports)?)$"},
    {"user": "crowded_jobs", "vhost": "/",
     "configure": "^(crowded[.]events|jobs|jobs[.]dlq)$",
     "write": "^(crowded[.]events|jobs|amq[.]default)$",
     "read": "^(crowded[.]events|jobs)$"},
    {"user": "crowded_notifications", "vhost": "/",
     "configure": "^(crowded[.]events|notifications|notifications[.]dlq)$",
     "write": "^(notifications|amq[.]default)$",
     "read": "^(crowded[.]events|notifications)$"}
  ]
}
JSON
} >"${DEFINITIONS}"

# The metrics endpoint (port 15692) asks for a user tagged monitoring.
printf 'load_definitions = %s\nprometheus.authentication.enabled = true\n' "${DEFINITIONS}" >"${CONF}"
chown rabbitmq:rabbitmq "${DEFINITIONS}" "${CONF}"

exec docker-entrypoint.sh rabbitmq-server
