package cn.iocoder.yudao.module.promotion.service.diy;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.databind.node.TextNode;

import java.util.function.UnaryOperator;

/**
 * 复制装修包的 JSON 结构，由导入、导出各自决定如何替换文本中的素材地址。
 */
final class DiyPackageTextRewriter {

    private DiyPackageTextRewriter() {
    }

    static JsonNode rewrite(JsonNode value, UnaryOperator<String> replaceText) {
        if (value.isObject()) {
            ObjectNode result = value.deepCopy();
            value.fields().forEachRemaining(field ->
                    result.set(field.getKey(), rewrite(field.getValue(), replaceText)));
            return result;
        }
        if (value.isArray()) {
            ArrayNode result = JsonNodeFactory.instance.arrayNode();
            value.forEach(child -> result.add(rewrite(child, replaceText)));
            return result;
        }
        return value.isTextual() ? TextNode.valueOf(replaceText.apply(value.asText())) : value;
    }

}
