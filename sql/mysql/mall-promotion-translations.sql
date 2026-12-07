-- Apply after the mall promotion tables are installed.
ALTER TABLE promotion_article ADD COLUMN translations JSON NULL COMMENT '商城文章译文';
ALTER TABLE promotion_article_category ADD COLUMN translations JSON NULL COMMENT '商城文章分类译文';
ALTER TABLE promotion_banner ADD COLUMN translations JSON NULL COMMENT '商城轮播图译文';
ALTER TABLE promotion_coupon_template ADD COLUMN translations JSON NULL COMMENT '商城优惠券模板译文';
ALTER TABLE promotion_diy_template ADD COLUMN translations JSON NULL COMMENT '商城装修模板译文';
ALTER TABLE promotion_diy_page ADD COLUMN translations JSON NULL COMMENT '商城装修页面译文';
