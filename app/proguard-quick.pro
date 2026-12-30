# Test builds that only the emulator walks take (-PntQuick=true, .github/workflows/neon-os.yml): R8
# shrinks as ever but optimises nothing, which is five of the seven minutes it takes. What goes to a
# box or a TV, the health pass's numbers and every full run are always built with the optimiser on.
-dontoptimize
