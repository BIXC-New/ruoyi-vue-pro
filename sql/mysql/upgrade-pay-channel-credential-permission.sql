-- Web queries never return credential material. No ordinary role receives rotation by default.
INSERT INTO system_menu (name,permission,type,sort,parent_id)
SELECT '支付渠道凭据轮换','pay:channel:rotate-credential',3,90,old.parent_id
FROM system_menu old
WHERE old.permission='pay:channel:update' AND old.deleted=b'0'
  AND NOT EXISTS (SELECT 1 FROM system_menu WHERE permission='pay:channel:rotate-credential' AND deleted=b'0')
ORDER BY old.id LIMIT 1;
