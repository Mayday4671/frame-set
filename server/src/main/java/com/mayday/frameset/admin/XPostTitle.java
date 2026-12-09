package com.mayday.frameset.admin;

import java.util.Arrays;
import java.util.List;
import java.util.regex.Pattern;

/**
 * X 帖子自动拟题启发式工具。
 * <p>优先提取帖文中显式声明的标题行；否则对提示词分句去噪（剔除生成指令前缀与画幅/参数描述），
 * 针对人像摄影提炼场景与色调短语，或选取首个包含视觉主体词的短句并按中英文字符数合理截断。</p>
 */
final class XPostTitle {
    private static final Pattern EXPLICIT_TITLE = Pattern.compile(
            "(?im)^\\h*(?:[#>]+\\h*)?(?:\\*\\*)?(?:标题|作品名称|title)(?:\\*\\*)?\\h*[:：]\\h*(?:\\*\\*)?([^\\r\\n]+)");
    private static final Pattern CLAUSE = Pattern.compile("[\\r\\n。！？；!?;，,]+|\\.(?=\\s|$)");
    private static final Pattern INTRO = Pattern.compile(
            "(?iu)^(?:请?(?:帮我)?(?:生成|制作|创作|绘制|设计|拍摄|输出)\\h*(?:一[张幅个组]\\h*)?|一[张幅名位只辆对朵束条座间个]\\h*|(?:please\\s+)?(?:generate|create|draw|render|design)\\s+(?:(?:an?|the)\\s+)?|(?:an?|the)\\s+)");
    private static final Pattern PARAMETERS = Pattern.compile(
            "(?iu)^(?:https?://|画幅|构图|比例|分辨率|输出|负面提示词|反向提示词|模型|清晰度|镜头|角度|焦点|高质量输出要求|(?:aspect ratio|resolution|negative prompt|sampling|seed|--\\w+)\\b|\\d+\\s*[:：/x×]\\s*\\d+|\\d+\\s*(?:k\\b|mm\\b|像素)|(?:紧凑的)?(?:竖幅|横幅|头肩近景|半身近景|近景|特写|全景|高细节|电影质感|高清)$|(?:图[片像]|作品|image|picture|illustration)$)");
    private static final Pattern PORTRAIT = Pattern.compile("人像摄影|写实人像|人物肖像|肖像摄影");
    private static final Pattern SETTING = Pattern.compile("(?:倚|躺|靠|坐|站|漫步|行走|奔跑)(?:着|卧)?(?:在|于)([\\p{IsHan}]{2,22})$");
    private static final Pattern PORTRAIT_STYLE = Pattern.compile("黑白|复古|胶片|写实|暖色调?|暖光|暖调|冷色调?|冷光|冷调");
    private static final Pattern VISUAL_SUBJECT = Pattern.compile(
            "(?i)女孩|男孩|女性|男性|模特|猫|犬|狗|机器人|街景|城市|建筑|森林|海滩|山脉|湖泊|肖像|插画|水彩|静物|汽车|产品|\\b(?:portrait|woman|man|child|cat|dog|robot|forest|city|building|mountain|ocean|still life|watercolor)\\b");

    private XPostTitle() {}

    /**
     * 根据帖子原文、提取后的提示词与作者名生成推荐作品标题。
     */
    static String suggest(String postText, String prompt, String author) {
        var explicit = EXPLICIT_TITLE.matcher(postText);
        if (explicit.find()) {
            String title = explicit.group(1).replaceFirst("\\*\\*\\h*$", "").strip();
            if (!title.isEmpty()) return limit(title);
        }

        var clauses = Arrays.stream(CLAUSE.split(prompt, 40))
                .map(String::strip)
                .map(part -> INTRO.matcher(part).replaceFirst(""))
                .filter(part -> !part.isBlank() && !PARAMETERS.matcher(part).find())
                .limit(16).toList();
        if (clauses.isEmpty()) return "@" + author + " 的 X 帖子";
        if (clauses.stream().anyMatch(part -> PORTRAIT.matcher(part).find())) {
            return portrait(clauses);
        }
        return limit(clauses.stream().filter(part -> VISUAL_SUBJECT.matcher(part).find()).findFirst().orElse(clauses.getFirst()));
    }

    /**
     * 针对人像类提示词组合“场景位置 + 色调风格 + 人像”生成更自然的中文标题。
     */
    private static String portrait(List<String> clauses) {
        var style = PORTRAIT_STYLE.matcher(String.join("，", clauses));
        String tone = style.find() ? style.group().replaceFirst("暖(?:色调?|光)", "暖调").replaceFirst("冷(?:色调?|光)", "冷调") : "";
        for (String part : clauses) {
            var setting = SETTING.matcher(part);
            if (!setting.find()) continue;
            String place = setting.group(1).replaceAll("的(?:蓬松|柔软|厚实)", "");
            if (place.isEmpty()) continue;
            String last = place.substring(place.length() - 1);
            String location = "上中里旁前边下".contains(last) ? place : place + "中";
            return limit(location + "的" + tone + "人像");
        }
        return tone + "人像摄影";
    }

    /**
     * 按字符脚本限制标题最大长度（含汉字不超过 36 字符，纯拉丁文本不超过 72 字符且优先在词边界截断）。
     */
    private static String limit(String title) {
        int max = title.codePoints().anyMatch(cp -> Character.UnicodeScript.of(cp) == Character.UnicodeScript.HAN) ? 36 : 72;
        if (title.codePointCount(0, title.length()) <= max) return title;
        String shortened = title.substring(0, title.offsetByCodePoints(0, max));
        int lastSpace = shortened.lastIndexOf(' ');
        return (max == 72 && lastSpace > 32 ? shortened.substring(0, lastSpace) : shortened).stripTrailing();
    }
}
