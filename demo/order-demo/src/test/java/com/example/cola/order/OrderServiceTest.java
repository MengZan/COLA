package com.example.cola.order;

import com.alibaba.cola.dto.SingleResponse;
import com.alibaba.cola.extension.BizScenario;
import com.example.cola.order.client.api.OrderServiceI;
import com.example.cola.order.client.dto.ErrorCode;
import com.example.cola.order.client.dto.GetOrderQry;
import com.example.cola.order.client.dto.OperateType;
import com.example.cola.order.client.dto.OrderCO;
import com.example.cola.order.client.dto.OrderOperateCmd;
import com.example.cola.order.client.dto.PlaceOrderCmd;
import com.example.cola.order.infrastructure.config.Bootstrap;

/**
 * 服务级回归测试，使用真实扩展点、异常处理、状态机与内存 Gateway。
 * 不依赖测试框架；显式抛出 AssertionError，未开启 JVM -ea 时也有效。
 * 运行：./run.sh --test（独立 JVM，避免状态机重复注册）。
 */
public class OrderServiceTest {

    public static void main(String[] args) {
        OrderServiceI service = new Bootstrap().getOrderService();
        shouldRejectShippingUnpaidOrderWithoutChangingStoredState(service);
        System.out.println("PASS: 未支付订单发货被拒绝，且持久化状态保持 WAIT_PAY（1 个测试通过）");
    }

    private static void shouldRejectShippingUnpaidOrderWithoutChangingStoredState(OrderServiceI service) {
        // Given：成功创建一个待支付的天猫订单。
        PlaceOrderCmd place = new PlaceOrderCmd();
        place.setBizScenario(BizScenario.valueOf("tmall", "placeOrder", "normal"));
        place.setBuyerId("test-buyer");
        place.setItemName("测试商品");
        place.setQuantity(1);
        place.setUnitPriceCent(100000L);
        place.setAddress("测试收货地址");
        SingleResponse<OrderCO> created = service.placeOrder(place);
        check(created.isSuccess(), "创建订单应成功，实际错误码=" + created.getErrCode());
        check(created.getData() != null, "创建订单应返回订单数据");
        String orderId = created.getData().getOrderId();
        check(orderId != null && !orderId.isEmpty(), "创建订单应返回有效订单号");
        check("WAIT_PAY".equals(created.getData().getState()), "新订单应处于 WAIT_PAY 状态");

        // When：未支付就请求发货。
        OrderOperateCmd ship = new OrderOperateCmd();
        ship.setOrderId(orderId);
        ship.setOperateType(OperateType.SHIP);
        SingleResponse<OrderCO> rejected = service.operateOrder(ship);

        // Then：业务异常应被服务层转为失败响应，不能误报发货成功。
        check(!rejected.isSuccess(), "未支付订单发货应失败");
        check(ErrorCode.B_ORDER_STATE_ILLEGAL.getErrCode().equals(rejected.getErrCode()),
                "应返回非法状态错误码，实际=" + rejected.getErrCode());

        // 重新走查询链路，避免仅检查操作响应而漏掉存储中的错误状态变更。
        GetOrderQry query = new GetOrderQry();
        query.setOrderId(orderId);
        SingleResponse<OrderCO> stored = service.getOrder(query);
        check(stored.isSuccess(), "失败操作后订单应仍可查询");
        check(stored.getData() != null, "查询应返回订单数据");
        check(orderId.equals(stored.getData().getOrderId()), "查询应返回同一订单");
        check("WAIT_PAY".equals(stored.getData().getState()),
                "非法发货不能改变存储状态，实际=" + stored.getData().getState());
    }

    private static void check(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }
}
