# Los golpes: cuánto duelen, cuánto empujan, y si llegan.
vida() { orden "data get entity ${1:-@e[tag=blanco,limit=1]} Health" | grep -oE '[0-9.]+f' | tr -d f | tail -1; }
blanco() { hacer "kill @e[type=!player]"; hacer "summon $1 0.5 200 2.5 {NoAI:1b,Silent:1b,Tags:[\"blanco\"]${2:-}}"; sleep 0.6; }
pegar() { ctl look-at 0.5 200.8 2.5 > /dev/null; ctl attack > /dev/null; sleep 0.7; }
hacer "tp @s 0.5 200 0.5 0 0"; hacer "time set midnight" # de día los zombis se queman

# Primero, que con todos los mods puestos lo de siempre siga dando los números de Minecraft.
blanco cow; hacer "damage @e[tag=blanco,limit=1] 4 minecraft:player_attack by @s"
ver "una vaca sin armadura pierde justo lo que dice el golpe" '^6(\.0)?$' "$(vida)"
blanco zombie; hacer "damage @e[tag=blanco,limit=1] 10 minecraft:player_attack by @s"
ver "un zombi resiste un poco, como en Minecraft (10 hacen 9,84)" '^10\.1(6|59|60)' "$(vida)"
blanco cow ',equipment:{body:{id:"minecraft:diamond_chestplate",count:1}}'; blanco zombie ',equipment:{chest:{id:"minecraft:diamond_chestplate",count:1,components:{"minecraft:enchantments":{"minecraft:protection":4}}}}'; sleep 0.6
hacer "damage @e[tag=blanco,limit=1] 10 minecraft:player_attack by @s"; con=$(vida)
ver "y con armadura encantada resiste más" '^si$' "$(awk -v v="$con" 'BEGIN {print (v > 11 && v < 15) ? "si" : v}')"
hacer "effect clear @s"; hacer "effect give @s absorption 60 0"; sleep 0.6; hacer "damage @s 6 minecraft:generic"; sleep 0.3
ver "los corazones dorados van primero" '^18(\.0)?$' "$(vida @s)"
hacer "effect clear @s"; hacer "effect give @s instant_health 1 4"; sleep 0.6

# Creative One-Punch: en creativo, a mano limpia, todo muere de un golpe.
hacer "gamemode creative"; ctl select 1 > /dev/null; hacer "clear @s"
blanco iron_golem; pegar; ver "en creativo, un puñetazo mata a un gólem de hierro" 'No entity' "$(orden 'data get entity @e[tag=blanco,limit=1,nbt={DeathTime:0s}] Health')"
hacer "item replace entity @s hotbar.0 with iron_sword"; sleep 0.5; blanco iron_golem; pegar
ver "con una espada, no" '^9[0-9]' "$(vida)"
hacer "gamemode survival"; hacer "clear @s"; blanco iron_golem; sleep 0.5; pegar
ver "y en supervivencia, tampoco" '^99' "$(vida)"

# Farmer's Delight: los cuchillos empujan menos.
pegar_seguro() { # una vez de cada muchas el juego no toma el clic del probador; se repite solo si la vaca sigue entera, y se dice
  local n; for n in 1 2 3; do pegar; [ "$(vida)" = 200.0 ] || break; done
  [ $n = 1 ] || echo "  hicieron falta $n clics" >&2
}
empuje() {
  hacer "clear @s"; hacer "item replace entity @s hotbar.0 with $1"; hacer "kill @e[type=!player]"
  hacer 'summon armor_stand 0.5 200 6.5'; hacer 'summon cow 0.5 200 2.5 {Tags:["blanco"],Silent:1b,attributes:[{id:"minecraft:movement_speed",base:0.0},{id:"minecraft:max_health",base:200.0}],Health:200f}'; sleep 0.9
  local a b; a=$(orden "data get entity @e[tag=blanco,limit=1] Pos[2]" | grep -oE '[0-9.]+d'); pegar_seguro; b=$(orden "data get entity @e[tag=blanco,limit=1] Pos[2]" | grep -oE '[0-9.]+d')
  awk -v a="${a%d}" -v b="${b%d}" 'BEGIN {printf "%.3f", b - a}'
}
palo=$(empuje stick); cuchillo=$(empuje farmersdelight:iron_knife)
ver "un cuchillo empuja menos que un palo" '^si$' "$(awk -v p="$palo" -v c="$cuchillo" 'BEGIN {print (p > 0.2 && c > 0.05 && c < p - 0.05) ? "si" : "palo " p ", cuchillo " c}')"
hacer "clear @s"; hacer "kill @e[type=!player]"
