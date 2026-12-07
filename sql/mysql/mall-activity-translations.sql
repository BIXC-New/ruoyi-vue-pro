-- Apply after the mall promotion activity tables are installed.
ALTER TABLE promotion_seckill_activity ADD COLUMN translations JSON NULL COMMENT '商城促销活动译文';
ALTER TABLE promotion_combination_activity ADD COLUMN translations JSON NULL COMMENT '商城促销活动译文';
ALTER TABLE promotion_bargain_activity ADD COLUMN translations JSON NULL COMMENT '商城促销活动译文';
ALTER TABLE promotion_reward_activity ADD COLUMN translations JSON NULL COMMENT '商城促销活动译文';
ALTER TABLE promotion_point_activity ADD COLUMN translations JSON NULL COMMENT '商城促销活动译文';
ALTER TABLE promotion_discount_activity ADD COLUMN translations JSON NULL COMMENT '商城促销活动译文';
