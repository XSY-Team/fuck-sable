package dev.fucksable.mixin;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.systems.RenderSystem;
import dev.fucksable.fix.FixRegistry;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 修复 Create Diesel Generators 实体过滤器物品在创造模式搜索索引后台线程构建 Tooltip 时的客户端崩溃。
 * <p>
 * 崩溃：{@code IllegalStateException: Encountered GL error off-thread @ ...}
 * <pre>
 * at InputConstants.isKeyDown
 * at com.simibubi.create.AllKeys.isKeyDown
 * at com.simibubi.create.AllKeys.shiftDown
 * at com.jesz.createdieselgenerators.content.entity_filter.EntityFilterItem.appendHoverText
 * ...
 * at SessionSearchTrees.updateCreativeTooltips (ForkJoinPool worker)
 * </pre>
 * 原版 {@code SessionSearchTrees.updateCreativeTooltips} 会在 {@code Util.backgroundExecutor()}
 * 的后台线程遍历创造模式物品并调用 {@code ItemStack.getTooltipLines} 来构建搜索索引。
 * Create Diesel Generators 的 {@code EntityFilterItem.appendHoverText} 无条件调用
 * {@code AllKeys.shiftDown()}，最终执行 {@code InputConstants.isKeyDown -> GLFW.glfwGetKey}。
 * GLFW 只能在主/渲染线程调用，后台线程调用会触发 GLFW 错误回调，进而抛出异常导致客户端崩溃。
 * <p>
 * 修复方式：在 {@code InputConstants.isKeyDown} 入口检查当前线程是否为渲染线程；
 * 非渲染线程直接返回 false（后台构建搜索索引时本来也不应该读取实时按键状态）。
 * 渲染线程上的正常按键查询行为不受影响。
 */
@Mixin(InputConstants.class)
public class OffThreadKeyQueryGuardMixin {

    @Inject(method = "isKeyDown(JI)Z", at = @At("HEAD"), cancellable = true)
    private static void fucksable$guardOffThreadKeyQuery(long window, int key, CallbackInfoReturnable<Boolean> cir) {
        if (!FixRegistry.isEnabled("cdg-offthread-tooltip-fix")) return;
        if (RenderSystem.isOnRenderThread()) return;

        cir.setReturnValue(false);
    }
}
