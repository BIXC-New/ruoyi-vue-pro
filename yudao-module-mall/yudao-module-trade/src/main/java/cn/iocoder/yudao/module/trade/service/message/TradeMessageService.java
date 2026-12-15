package cn.iocoder.yudao.module.trade.service.message;


/**
 * Trade 消息 service 接口
 *
 * @author HUIHUI
 */
public interface TradeMessageService {

    void publish(TradeLifecycleEvent event);

}
