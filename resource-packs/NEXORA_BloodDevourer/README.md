# NEXORA Blood Devourer

Bedrock resource-pack source for the custom NEXORA boss entity `nexora:blood_devourer`.

Includes idle and walking cycles, a claw-swipe attack, ground-slam, hurt and death clips. The runtime controller now routes stationary attacks into the slam animation and activates hurt/death states when the entity state changes.

The slam attack also creates three expanding damaging shockwave rings after the initial impact. Ring radii and bonus damage are configurable in the plugin `config.yml`.

Build output: `NEXORA_BloodDevourer.mcpack`.


Texture palette expanded in pack version 1.0.24: burgundy, violet, teal, blue, moss, ember-orange and ivory materials.
 

Version 1.0.24 enlarges the creature by 25% and adds layered brow, cheek, fang, forearm, shin, neck and spine geometry. Materials are now coordinated around muted blood-red flesh, charcoal armor, aged bone and subdued teal accents.


Version 1.0.25 connects the previously unused slam, hurt and death animations to the runtime controller. The plugin now warns players before the ground slam and escalates into blood fury at 65% health and final frenzy at 30% health, increasing movement speed, damage, reach and shockwave count.
