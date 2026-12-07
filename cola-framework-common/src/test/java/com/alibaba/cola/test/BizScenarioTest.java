package com.alibaba.cola.test;

import com.alibaba.cola.extension.BizScenario;
import org.junit.Assert;
import org.junit.Test;

/**
 * BizScenario 单元测试。
 *
 * <p>BizScenario 是 COLA 扩展点机制的三级定位坐标（bizId + useCase + scenario），
 * 它的 <b>getIdentityWithDefaultScenario() / getIdentityWithDefaultUseCase()</b>
 * 是一对<b>带副作用的 getter</b>：在返回兜底坐标的同时，会把当前对象的
 * scenario / useCase <b>就地</b>改写成默认值。
 *
 * <p>本测试类把这两件事都钉死：
 * <ol>
 *   <li>坐标拼装规则（正常语义）；</li>
 *   <li>兜底查找的副作用（真实语义）——包括「A 实例被降级不影响 B 实例」这类
 *       使用方必须知道的边界，避免调用方在同一个 Command 内连续用扩展点时被"降级坐标"坑到。</li>
 * </ol>
 *
 * @author COLA
 */
public class BizScenarioTest {

    // ==================== 正常语义：坐标拼装 ====================

    /**
     * 三段齐全时，getUniqueIdentity 应为 "bizId.useCase.scenario"。
     */
    @Test
    public void testValueOfWithFullIdentity() {
        BizScenario bizScenario = BizScenario.valueOf("tmall", "placeOrder", "88vip");

        Assert.assertEquals("tmall.placeOrder.88vip", bizScenario.getUniqueIdentity());
    }

    /**
     * 只给 bizId + useCase 时，scenario 应落到默认占位符。
     */
    @Test
    public void testValueOfWithoutScenario() {
        BizScenario bizScenario = BizScenario.valueOf("tmall", "placeOrder");

        Assert.assertEquals("tmall.placeOrder." + BizScenario.DEFAULT_SCENARIO, bizScenario.getUniqueIdentity());
    }

    /**
     * 只给 bizId 时，useCase 与 scenario 都应落到默认占位符。
     */
    @Test
    public void testValueOfWithOnlyBizId() {
        BizScenario bizScenario = BizScenario.valueOf("taobao");

        Assert.assertEquals("taobao." + BizScenario.DEFAULT_USE_CASE + "." + BizScenario.DEFAULT_SCENARIO,
                bizScenario.getUniqueIdentity());
    }

    /**
     * newDefault() 应返回三个占位符齐全的坐标。
     */
    @Test
    public void testNewDefault() {
        BizScenario bizScenario = BizScenario.newDefault();

        Assert.assertEquals(BizScenario.DEFAULT_BIZ_ID + "." + BizScenario.DEFAULT_USE_CASE + "."
                + BizScenario.DEFAULT_SCENARIO, bizScenario.getUniqueIdentity());
    }

    /**
     * 占位符字面值属于对外契约（ExtensionExecutor 的三级查找依赖它们），不能随意改。
     */
    @Test
    public void testDefaultPlaceholders() {
        Assert.assertEquals("#defaultBizId#", BizScenario.DEFAULT_BIZ_ID);
        Assert.assertEquals("#defaultUseCase#", BizScenario.DEFAULT_USE_CASE);
        Assert.assertEquals("#defaultScenario#", BizScenario.DEFAULT_SCENARIO);
    }

    // ==================== 边界语义：兜底查找的副作用 ====================

    /**
     * getIdentityWithDefaultScenario()：
     * 返回把 scenario 置为默认后的坐标，<b>并且</b>会把自身的 scenario 就地改写成默认值。
     */
    @Test
    public void testGetIdentityWithDefaultScenario() {
        BizScenario bizScenario = BizScenario.valueOf("tmall", "placeOrder", "88vip");

        String identity = bizScenario.getIdentityWithDefaultScenario();

        // 返回值：scenario 已被降级为默认占位符
        Assert.assertEquals("tmall.placeOrder." + BizScenario.DEFAULT_SCENARIO, identity);
        // 副作用：对象自身的坐标也跟着降级了
        Assert.assertEquals("tmall.placeOrder." + BizScenario.DEFAULT_SCENARIO, bizScenario.getUniqueIdentity());
    }

    /**
     * getIdentityWithDefaultUseCase()：
     * 返回把 useCase 与 scenario 一起置为默认后的坐标，<b>并且</b>两者都会被就地改写。
     */
    @Test
    public void testGetIdentityWithDefaultUseCase() {
        BizScenario bizScenario = BizScenario.valueOf("tmall", "placeOrder", "88vip");

        String identity = bizScenario.getIdentityWithDefaultUseCase();

        Assert.assertEquals("tmall." + BizScenario.DEFAULT_USE_CASE + "." + BizScenario.DEFAULT_SCENARIO, identity);
        Assert.assertEquals("tmall." + BizScenario.DEFAULT_USE_CASE + "." + BizScenario.DEFAULT_SCENARIO,
                bizScenario.getUniqueIdentity());
    }

    /**
     * 副作用是幂等的：连续调用两次默认查找，结果与调用一次一致。
     */
    @Test
    public void testDefaultLookupIsIdempotent() {
        BizScenario bizScenario = BizScenario.valueOf("tmall", "placeOrder", "88vip");

        String first = bizScenario.getIdentityWithDefaultScenario();
        String second = bizScenario.getIdentityWithDefaultScenario();

        Assert.assertEquals(first, second);
        Assert.assertEquals(first, bizScenario.getUniqueIdentity());
    }

    /**
     * 【真实坑】兜底查找会"污染"调用方持有的坐标：
     * 一个 Command 内连续用两个扩展点时，第二次拿到的已经是第一次降级后的坐标。
     *
     * <p>demo/order-demo 的 PlaceOrderCmdExe 正是靠"每次调用克隆一份新 BizScenario"来规避的，
     * 本用例把该行为显式钉住，避免有人误以为原对象不会被改动。
     */
    @Test
    public void testScenarioDegradedAfterDefaultLookup() {
        BizScenario bizScenario = BizScenario.valueOf("tmall", "placeOrder", "88vip");

        // 第一次扩展点定位：命中完整坐标
        Assert.assertEquals("tmall.placeOrder.88vip", bizScenario.getUniqueIdentity());
        // 兜底查找发生
        bizScenario.getIdentityWithDefaultScenario();
        // 第二次扩展点定位：坐标已被降级，不再是原来的 88vip
        Assert.assertEquals("tmall.placeOrder." + BizScenario.DEFAULT_SCENARIO, bizScenario.getUniqueIdentity());
    }

    /**
     * valueOf 每次都返回新实例：一个实例被兜底查找降级，<b>不影响</b>另一个实例。
     *
     * <p>这是"克隆新 BizScenario"这种规避写法能够生效的前提。
     */
    @Test
    public void testInstancesAreIndependent() {
        BizScenario used = BizScenario.valueOf("tmall", "placeOrder", "88vip");
        BizScenario untouched = BizScenario.valueOf("tmall", "placeOrder", "88vip");

        used.getIdentityWithDefaultScenario();

        Assert.assertEquals("tmall.placeOrder." + BizScenario.DEFAULT_SCENARIO, used.getUniqueIdentity());
        Assert.assertEquals("tmall.placeOrder.88vip", untouched.getUniqueIdentity());
    }

    /**
     * 未发生过兜底查找时，原始坐标始终保持不变（getUniqueIdentity 是纯读操作）。
     */
    @Test
    public void testGetUniqueIdentityIsSideEffectFree() {
        BizScenario bizScenario = BizScenario.valueOf("tmall", "placeOrder", "88vip");

        Assert.assertEquals("tmall.placeOrder.88vip", bizScenario.getUniqueIdentity());
        Assert.assertEquals("tmall.placeOrder.88vip", bizScenario.getUniqueIdentity());
        Assert.assertEquals("tmall.placeOrder.88vip", bizScenario.getUniqueIdentity());
    }

    /**
     * 兜底查找后再取默认坐标，getIdentityWithDefaultUseCase 应把 useCase 一并降级，
     * 形成 ExtensionExecutor 第三跳使用的 "bizId.#defaultUseCase#.#defaultScenario#"。
     */
    @Test
    public void testFallThroughToDefaultUseCaseLevel() {
        BizScenario bizScenario = BizScenario.valueOf("taobao", "placeOrder", "normal");

        // 第二跳：默认场景
        Assert.assertEquals("taobao.placeOrder." + BizScenario.DEFAULT_SCENARIO,
                bizScenario.getIdentityWithDefaultScenario());
        // 第三跳：默认用例 + 默认场景
        Assert.assertEquals("taobao." + BizScenario.DEFAULT_USE_CASE + "." + BizScenario.DEFAULT_SCENARIO,
                bizScenario.getIdentityWithDefaultUseCase());
    }
}
