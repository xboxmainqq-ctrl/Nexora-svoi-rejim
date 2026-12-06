# Prefix migration

The former NEXORA_Prefix plugin is now implemented by NEXORA_Core to avoid a second rank/chat formatter.

Commands: `/prefix set <player> <prefix>`, `/prefix remove <player>`, `/prefix list`.

The migration reads `NEXORA_Prefix/players.yml`, validates UUIDs and visible prefix length, and never overwrites an existing Core JSON prefix. The custom prefix is included in chat and Survival name-tag display.
