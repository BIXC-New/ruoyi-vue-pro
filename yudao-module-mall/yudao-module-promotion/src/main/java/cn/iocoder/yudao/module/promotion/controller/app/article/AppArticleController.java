package cn.iocoder.yudao.module.promotion.controller.app.article;

import cn.iocoder.yudao.framework.common.pojo.CommonResult;
import cn.iocoder.yudao.framework.common.pojo.PageResult;
import cn.iocoder.yudao.module.product.util.MallLanguage;
import cn.iocoder.yudao.module.promotion.controller.app.article.vo.article.AppArticlePageReqVO;
import cn.iocoder.yudao.module.promotion.controller.app.article.vo.article.AppArticleRespVO;
import cn.iocoder.yudao.module.promotion.convert.article.ArticleConvert;
import cn.iocoder.yudao.module.promotion.dal.dataobject.article.ArticleDO;
import cn.iocoder.yudao.module.promotion.service.article.ArticleService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.Parameters;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.annotation.security.PermitAll;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import jakarta.annotation.Resource;
import java.util.List;

import static cn.iocoder.yudao.framework.common.pojo.CommonResult.success;
import static cn.iocoder.yudao.framework.common.util.collection.CollectionUtils.convertList;

@Tag(name = "用户 APP - 文章", description = "供商城买家使用，涵盖文章相关接口。涉及个人记录的操作按当前账户范围处理。")
@RestController
@RequestMapping("/promotion/article")
@Validated
public class AppArticleController {

    @Resource
    private ArticleService articleService;

    @GetMapping("/list")
    @Operation(summary = "获得文章详情列表", description = "查询文章列表；返回符合请求条件的记录，供相关页面展示或选择。")
    @Parameters({
            @Parameter(name = "recommendHot", description = "是否热门", example = "false"), // 场景一：查看指定的文章
            @Parameter(name = "recommendBanner", description = "是否轮播图", example = "false") // 场景二：查看指定的文章
    })
    @PermitAll
    public CommonResult<List<AppArticleRespVO>> getArticleList(
            @RequestParam(value = "recommendHot", required = false) Boolean recommendHot,
            @RequestParam(value = "recommendBanner", required = false) Boolean recommendBanner) {
        List<ArticleDO> articles = articleService.getArticleCategoryListByRecommend(recommendHot, recommendBanner);
        return success(convertList(articles, this::localizedArticle));
    }

    @GetMapping("/page")
    @Operation(summary = "获得文章详情分页", description = "按请求条件分页查询文章，返回记录列表和总数。")
    @PermitAll
    public CommonResult<PageResult<AppArticleRespVO>> getArticlePage(AppArticlePageReqVO pageReqVO) {
        PageResult<ArticleDO> page = articleService.getArticlePage(pageReqVO);
        return success(new PageResult<>(convertList(page.getList(), this::localizedArticle), page.getTotal()));
    }

    @GetMapping("/get")
    @Operation(summary = "获得文章详情", description = "根据请求标识查询指定文章的明细。")
    @Parameters({
            @Parameter(name = "id", description = "文章编号", example = "1024"),
            @Parameter(name = "title", description = "文章标题", example = "1024"),
    })
    @PermitAll
    public CommonResult<AppArticleRespVO> getArticle(@RequestParam(value = "id", required = false) Long id,
                                                     @RequestParam(value = "title", required = false) String title) {
        ArticleDO article = id != null ? articleService.getArticle(id)
                : articleService.getLastArticleByTitle(title);
        return success(localizedArticle(article));
    }

    private AppArticleRespVO localizedArticle(ArticleDO article) {
        if (article == null) {
            return null;
        }
        AppArticleRespVO response = ArticleConvert.INSTANCE.convert01(article);
        response.setTitle(MallLanguage.text(article.getTranslations(), "title", article.getTitle(), "Article"));
        response.setAuthor(MallLanguage.text(article.getTranslations(), "author", article.getAuthor()));
        response.setIntroduction(MallLanguage.text(article.getTranslations(), "introduction", article.getIntroduction()));
        response.setContent(MallLanguage.text(article.getTranslations(), "content", article.getContent(), ""));
        return response;
    }

    @PutMapping("/add-browse-count")
    @Operation(summary = "增加文章浏览量", description = "记录本次访问并更新文章浏览计数，不修改正文或发布状态。")
    @Parameter(name = "id", description = "文章编号", example = "1024")
    @PermitAll
    public CommonResult<Boolean> addBrowseCount(@RequestParam("id") Long id) {
        articleService.addArticleBrowseCount(id);
        return success(true);
    }

}