function initializeCoreMod() {
    var Opcodes = Java.type('org.objectweb.asm.Opcodes');
    var MethodInsnNode = Java.type('org.objectweb.asm.tree.MethodInsnNode');
    var loader = 'Crazer/cubeofinterest/cointcoregto/recipe/GtoCustomRecipeLoader';
    return {
        'cointcoregto_recipe_snapshot': {
            'target': { 'type': 'CLASS', 'name': 'com.gtocore.data.Data' },
            'transformer': function (node) {
                // In 0.5.6 clientInit calls commonInit and immediately freezes its EMI catalog.
                // Insert only on the successful path. The dedicated server has its own Forge event.
                for (var i = 0; i < node.methods.size(); i++) {
                    var method = node.methods.get(i);
                    if (method.name !== 'clientInit' || method.desc !== '()V') continue;
                    for (var insn = method.instructions.getFirst(); insn !== null; insn = insn.getNext()) {
                        if (insn.getOpcode() !== Opcodes.INVOKESTATIC || insn.owner !== node.name ||
                            insn.name !== 'commonInit' || insn.desc !== '()V') continue;
                        method.instructions.insert(insn, new MethodInsnNode(
                                Opcodes.INVOKESTATIC, loader, 'afterGtoBake', '()V', false));
                        return node;
                    }
                    print('[CointCoreGTO] Unknown GTO clientInit layout, skipping EMI snapshot hook');
                }
                return node;
            }
        }
    };
}
