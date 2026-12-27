# Farmer's Delight: la cerca de cuerda se une solo con las suyas. Una de madera, al lado, no estira el brazo hacia ella.
hacer "fill 4 200 0 12 201 4 air"; hacer "setblock 6 200 2 oak_fence"; ctl tp 8.5 200 4.5 > /dev/null
hacer "setblock 7 200 2 farmersdelight:rope_fence"; hacer "setblock 6 200 3 oak_fence"; sleep 0.5
B=$(ctl block 6 200 2)
ver "la cerca de madera no se une a la de cuerda" 'east=false' "$B"
ver "y sí se une a otra de madera" 'south=true' "$B"
hacer "setblock 10 200 2 oak_fence_gate"; hacer "setblock 11 200 2 redstone_block"; sleep 0.5
ver "un portón se abre con redstone" 'open=true' "$(ctl block 10 200 2)"
hacer "fill 4 200 0 12 201 4 air"; ctl tp 0.5 200 0.5 > /dev/null
