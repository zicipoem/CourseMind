package com.coursemind.vector;

/**
 * 片段在原文中的位置。
 * <p>page / slide 的 start 与 end 相同；paragraph 表示段落区间（从 1 开始，闭区间）。</p>
 */
public record Locator(String type, int start, Integer end) {

    public static final String PAGE = "page";
    public static final String SLIDE = "slide";
    public static final String PARAGRAPH = "paragraph";

    public Locator {
        if (type == null || type.isBlank()) {
            throw new IllegalArgumentException("locator type 不能为空");
        }
        if (end == null) {
            end = start;
        }
        if (end < start) {
            throw new IllegalArgumentException("locator end 不能小于 start");
        }
    }

    public static Locator page(int page) {
        return new Locator(PAGE, page, page);
    }

    public static Locator slide(int slide) {
        return new Locator(SLIDE, slide, slide);
    }

    public static Locator paragraph(int start, int end) {
        return new Locator(PARAGRAPH, start, end);
    }

    /**
     * 给 Prompt 与前端展示用的中文位置描述。
     */
    public String display() {
        return switch (type) {
            case PAGE -> "第" + start + "页";
            case SLIDE -> "第" + start + "张幻灯片";
            case PARAGRAPH -> start == end ? "第" + start + "段" : "第" + start + "-" + end + "段";
            default -> "第" + start + "处";
        };
    }
}
