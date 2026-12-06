# NEXORA Menus port notes

The original 54-slot fake chest interface used raw Nukkit packets and temporary client blocks. This port uses supported ActionForms, retaining the same core sections and adding Cases, Quests, PvP, DonShop and Regions.

The Survival plugin keeps `/kit`; PvP kits are opened with `/pvpkit` to avoid duplicate command registration.
