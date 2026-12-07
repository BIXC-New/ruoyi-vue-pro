-- Apply after the mall product tables are installed.
ALTER TABLE product_spu ADD COLUMN translations JSON NULL COMMENT '商城商品译文';
ALTER TABLE product_category ADD COLUMN translations JSON NULL COMMENT '商城商品分类译文';
ALTER TABLE product_brand ADD COLUMN translations JSON NULL COMMENT '商城商品品牌译文';
ALTER TABLE product_property ADD COLUMN translations JSON NULL COMMENT '商城商品属性译文';
ALTER TABLE product_property_value ADD COLUMN translations JSON NULL COMMENT '商城商品属性值译文';
