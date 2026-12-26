package com.example.data

import com.example.model.PresetImage
import com.example.model.ProductCategory
import com.example.model.ProductInput

object SampleProducts {
    data class SeedItem(
        val id: String,
        val input: ProductInput
    )

    val items: List<SeedItem> = listOf(
        SeedItem(
            id = "sample_saw",
            input = ProductInput(
                name = "منشار كهربائي دائري 1800 واط",
                description = "منشار كهربائي دائري احترافي بقدرة 1800 واط وقرص فولاذي بقطر 185 ملم. مثالي لقص الخشب والصفائح الخشبية بدقة عالية وسرعة ثابتة مع مقبض مريح مضاد للانزلاق وحماية معدنية للشفرة.",
                priceDzd = 14500.0,
                category = ProductCategory.POWER_TOOLS,
                inStock = true,
                presetImageKey = PresetImage.SAW.key
            )
        ),
        SeedItem(
            id = "sample_hammer",
            input = ProductInput(
                name = "مطرقة فولاذية بمقبض مريح",
                description = "مطرقة نجارة وبناء مصنوعة من الفولاذ المقوى المقاوم للصدمات مع رأس مزدوج لنزع المسامير بسهولة. مقبض من الألياف الزجاجية مغلف بالمطاط لامتصاص الاهتزازات وتوفير ثبات ممتاز أثناء العمل اليومي.",
                priceDzd = 1850.0,
                category = ProductCategory.HAND_TOOLS,
                inStock = true,
                presetImageKey = PresetImage.HAMMER.key
            )
        ),
        SeedItem(
            id = "sample_pipe",
            input = ProductInput(
                name = "أنبوب سباكة PPR مع وصلات نحاسية",
                description = "مجموعة أنابيب سباكة PPR عالية الجودة مقاومة للحرارة والضغط المرتفع مع أكواع ووصلات نحاسية دقيقة لمنع التسرب. مناسبة لشبكات المياه الساخنة والباردة والتمديدات الصحية المنزلية والصناعية.",
                priceDzd = 680.0,
                category = ProductCategory.PLUMBING,
                inStock = true,
                presetImageKey = PresetImage.PIPE.key
            )
        ),
        SeedItem(
            id = "sample_vibrator",
            input = ProductInput(
                name = "هزاز خرسانة كهربائي محمول",
                description = "هزاز خرسانة كهربائي بقدرة عالية لإزالة الفقاعات الهوائية وضمان تماسك الصبة الخرسانية في الأساسات والأعمدة والأسقف. يأتي مع خرطوم معدني مرن بطول 2 متر ورأس هزاز متين مقاوم للتآكل.",
                priceDzd = 28900.0,
                category = ProductCategory.CONSTRUCTION,
                inStock = false,
                presetImageKey = PresetImage.VIBRATOR.key
            )
        )
    )
}
