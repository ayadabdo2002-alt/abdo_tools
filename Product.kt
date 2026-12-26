package com.example.model

import androidx.annotation.DrawableRes
import androidx.annotation.Keep
import androidx.annotation.StringRes
import com.example.R
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.util.Locale

enum class ProductCategory(
    val code: String,
    @param:StringRes val labelRes: Int
) {
    POWER_TOOLS("power_tools", R.string.category_power_tools),
    HAND_TOOLS("hand_tools", R.string.category_hand_tools),
    PLUMBING("plumbing", R.string.category_plumbing),
    CONSTRUCTION("construction", R.string.category_construction),
    OTHER("other", R.string.category_other);

    companion object {
        fun fromCode(raw: String?): ProductCategory =
            entries.firstOrNull { it.code == raw } ?: OTHER
    }
}

enum class PresetImage(
    val key: String,
    @param:DrawableRes val drawableRes: Int
) {
    SAW("saw", R.drawable.img_product_saw),
    HAMMER("hammer", R.drawable.img_product_hammer),
    PIPE("pipe", R.drawable.img_product_pipe),
    VIBRATOR("vibrator", R.drawable.img_product_vibrator);

    companion object {
        fun fromKey(raw: String?): PresetImage? =
            entries.firstOrNull { it.key == raw }
    }
}

@Keep
@IgnoreExtraProperties
data class Product(
    @DocumentId val id: String = "",
    val userId: String = "",
    val name: String = "",
    val description: String = "",
    val priceDzd: Double = 0.0,
    val category: String = ProductCategory.OTHER.code,
    val inStock: Boolean = true,
    val imageUrl: String? = null,
    val imageData: String? = null,
    val presetImageKey: String? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    val categoryEnum: ProductCategory
        get() = ProductCategory.fromCode(category)

    val presetImage: PresetImage?
        get() = PresetImage.fromKey(presetImageKey)

    fun formattedPrice(): String = PriceFormatter.formatDzd(priceDzd)
}

data class ProductInput(
    val name: String,
    val description: String,
    val priceDzd: Double,
    val category: ProductCategory,
    val inStock: Boolean,
    val imageUrl: String? = null,
    val imageData: String? = null,
    val presetImageKey: String? = null
)

object ProductConstraints {
    const val MAX_NAME_LENGTH = 120
    const val MAX_DESCRIPTION_LENGTH = 1500
    const val MAX_PRICE_DZD = 100_000_000.0
    const val MAX_IMAGE_URL_LENGTH = 2000
    const val MAX_IMAGE_DATA_LENGTH = 250_000
}

object PriceFormatter {
    private val symbols = DecimalFormatSymbols(Locale.US).apply {
        groupingSeparator = ' '
        decimalSeparator = '.'
    }

    private val integerFormat = DecimalFormat("#,##0", symbols)
    private val decimalFormat = DecimalFormat("#,##0.##", symbols)

    fun formatDzd(amount: Double): String {
        val numberPart = if (amount % 1.0 == 0.0) {
            integerFormat.format(amount)
        } else {
            decimalFormat.format(amount)
        }
        return "$numberPart دج"
    }

    fun formatInput(amount: Double): String =
        if (amount % 1.0 == 0.0) {
            amount.toLong().toString()
        } else {
            decimalFormat.format(amount).replace(" ", "")
        }

    fun parseInput(raw: String): Double? {
        val normalized = raw.trim()
            .replace(" ", "")
            .replace(',', '.')
        if (normalized.isEmpty()) return null
        val value = normalized.toDoubleOrNull() ?: return null
        if (!value.isFinite() || value < 0.0 || value > ProductConstraints.MAX_PRICE_DZD) {
            return null
        }
        return value
    }
}
