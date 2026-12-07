-- Apply after the mall delivery tables are installed.
ALTER TABLE trade_delivery_express ADD COLUMN translations JSON NULL COMMENT '商城快递公司译文';
ALTER TABLE trade_delivery_pick_up_store ADD COLUMN translations JSON NULL COMMENT '商城自提门店译文';
