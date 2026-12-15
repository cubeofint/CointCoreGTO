function initializeCoreMod() {
    var Opcodes = Java.type('org.objectweb.asm.Opcodes');
    var MethodInsnNode = Java.type('org.objectweb.asm.tree.MethodInsnNode');
    var VarInsnNode = Java.type('org.objectweb.asm.tree.VarInsnNode');
    var loader = 'Crazer/cubeofinterest/cointcoregto/recipe/GtoCustomRecipeLoader';
    return {
        'cointcoregto_project_types': {
            'target': { 'type': 'CLASS', 'name': 'com.gregtechceu.gtceu.common.data.GTRecipeTypes' },
            'transformer': function (node) {
                for (var i = 0; i < node.methods.size(); i++) {
                    var method = node.methods.get(i);
                    if (method.name === 'init' && method.desc === '()V') {
                        method.instructions.insert(new MethodInsnNode(Opcodes.INVOKESTATIC,
                            'Crazer/cubeofinterest/cointcoregto/industry/ProjectWorks', 'registerTypes', '()V', false));
                        return node;
                    }
                }
                throw new Error('Missing GTRecipeTypes.init for project recipes');
            }
        },
        'cointcoregto_gt_index': {
            'target': { 'type': 'CLASS', 'name': 'com.gregtechceu.gtceu.api.recipe.GTRecipeType' },
            'transformer': function (node) {
                for (var i = 0; i < node.methods.size(); i++) {
                    var method = node.methods.get(i);
                    if (method.name !== 'initDB' || method.desc !== '()V' ||
                        (method.access & (Opcodes.ACC_STATIC | Opcodes.ACC_NATIVE | Opcodes.ACC_ABSTRACT)) !== 0) continue;
                    // This is the last safe point before GTO finalizes its ingredient converters.
                    method.instructions.insert(new MethodInsnNode(Opcodes.INVOKESTATIC,
                            loader, 'beforeIndexBuild', '(Ljava/lang/Object;)V', false));
                    method.instructions.insert(new VarInsnNode(Opcodes.ALOAD, 0));
                    return node;
                }
                print('[CointCoreGTO] Unknown GTRecipeType layout, skipping index hook');
                return node;
            }
        },
        'cointcoregto_recipe_snapshot': {
            'target': { 'type': 'CLASS', 'name': 'com.gtocore.data.Data' },
            'transformer': function (node) {
                // In 0.5.6 clientInit calls commonInit and immediately freezes its EMI catalog.
                // Insert only on the successful path. The dedicated server has no EMI snapshot.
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
