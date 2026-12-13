package com.mayday.frameset.studio;

import java.util.regex.Pattern;

import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

/** 统一视觉与纯文本优化的输出约定，将案例标题与实际发送给生图模型的正文分开。 */
final class PromptOptimizationFormat {
    private static final Pattern IMAGE_DEPENDENCY = Pattern.compile(
            "参考图(?!案|样)|示例图|如图所示|(?:见|按)图(?:中|上|\\s*\\d|[一二三四])|原图(?!案|样)|底图|https?://"
                    + "|(?i:\\b(?:reference|input|source|attached|original)\\s+images?\\b)");

    private static final String SYSTEM_PROMPT = """
            把用户的草稿和提供的素材写成一份可直接用于文生图的中文提示词。最终生图模型只会收到这段文字，不会收到任何参考图或素材说明。
            素材编号仅用于理解输入。遇到“按照某张图”或“保留原图细节”一类要求，从实际可见画面或素材说明中提取细节，并改写成对成图的正向描述。正文不得出现参考图编号、图像链接、指向附件的话或要求上传图片的指令。

            描述同一位角色出现在同一幅画面中，将下列要素融合，并按需要分成自然段：
            - 人像与神态：具体描述可见的脸型轮廓、眉眼和五官比例、肤色与肤质、发型与发色、眼神与表情。使用可画出的外观文字，避免笼统地说保持同一张脸。
            - 服装与配饰：逐件说明服装的颜色、材质、版型、领口或袖型、内外叠穿、关键纹理与配饰。让衣料、褶皱和垂坠符合人物的动作和光线。
            - 姿势与构图：写清头部朝向和倾斜、目光、肩线与躯干扭转、重心、手臂及手指的位置和接触点、腿部弯曲及站位，以及相机视角、景别和人物在画面中的位置。人偶线稿只提供空间姿态，描述成图中的完整角色。
            - 场景、光线与画风：写出背景、环境氛围、光线方向、色调和目标画风。若有主图，描述其中实际要保留的场景、光线与未被其他槽位替换的元素。

            优先遵守用户明确指定的内容、画风和表情。人像素材负责外观，服装素材负责穿搭，姿势素材负责动作和构图；不要把各素材的背景、人物穿搭或动作混用。
            对没有提供或看不清的细节，使用草稿和素材说明；信息仍不足时可以做符合风格的合理创作，但不要把猜测当成对图片的观察，也不要凭空给出精确角度或来源人物的身份。
            用清晰具体的视觉语言，避免空泛形容和重复，不要输出前言、分析过程、Markdown 或多个版本。
            """;

    private static final Pattern TITLE_LINE = Pattern.compile(
            "^(?:\\*\\*)?(?:案例)?标题\\h*[:：]\\h*(.*?)(?:\\R|$)");
    private static final Pattern PROMPT_LABEL = Pattern.compile("^(?:生图提示词|提示词|正文)\\h*[:：]\\s*");

    private PromptOptimizationFormat() {}

    static String instructions(boolean includeCaseTitle) {
        return SYSTEM_PROMPT + (includeCaseTitle ? """
                同时为案例库拟一个简洁、具体的中文标题，突出画面主体和场景、光影或服饰特色，建议 8 到 18 个字。不要带引号、编号、模型名或时间戳。
                第一行严格按“案例标题：标题内容”输出，第二行起直接写完整的中文生图提示词正文。标题只用于案例库，正文不重复标题。
                """ : "只输出一份可直接粘贴的完整中文生图提示词正文。");
    }

    static PromptOptimizeService.OptimizeResult parse(String text, boolean includeCaseTitle,
                                                       String provider, String model, boolean usedVision) {
        String title = null;
        if (includeCaseTitle) {
            // 只提取明确标注的首行。模型仅返回正文时保留整段提示词，标题由保存弹窗兜底。
            var header = TITLE_LINE.matcher(text);
            if (header.find()) {
                String candidate = header.group(1).replace("**", "").strip();
                if (!candidate.isBlank() && candidate.length() <= 180 && !IMAGE_DEPENDENCY.matcher(candidate).find()) {
                    title = candidate;
                }
                text = PROMPT_LABEL.matcher(text.substring(header.end()).strip()).replaceFirst("").strip();
                if (text.isEmpty()) {
                    throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "AI 优化仅返回了标题，请重新优化。");
                }
            }
        }
        if (IMAGE_DEPENDENCY.matcher(text).find()) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "AI 优化结果仍引用图片，请重试或切换支持视觉的模型。");
        }
        return new PromptOptimizeService.OptimizeResult(text, title, provider, model, usedVision);
    }
}
