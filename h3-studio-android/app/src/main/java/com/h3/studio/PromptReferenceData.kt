package com.h3.studio

internal enum class PromptReference(
    val mode: String,
    val title: String,
    val summary: String,
    val usage: String,
    val assetPath: String,
) {
    MotionSkill(
        "motion", "动作迁移通用 Skill", "用于 AI 生成动作迁移提示词",
        "复制给 AI，结合角色参考图、视频时长和场景要求生成提示词。",
        "prompt_references/motion_skill.txt",
    ),
    MotionSimple(
        "motion", "动作迁移简单提示词", "角色替换与动作跟随",
        "Picture 1 为角色参考图，Video 1 为动作来源视频。复制后可粘贴到动作描述中，按需要调整风格与光照。",
        "prompt_references/motion_simple.txt",
    ),
    ImageSkill(
        "image", "H3 生图 Skill", "用于 AI 生成生图与图片编辑提示词",
        "复制给 AI，提供参考图片和生成或编辑要求，再将生成的提示词用于画面描述。",
        "prompt_references/image_skill.txt",
    ),
    ImagePose(
        "image", "生图动作模仿", "参考角色与姿态构图",
        "Picture 1 为角色参考图，Picture 2 为姿态与构图参考图。按此顺序添加图片，复制提示词到画面描述中。",
        "prompt_references/image_pose.txt",
    ),
}
