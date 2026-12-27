package com.oneexpire.app.core

import androidx.annotation.DrawableRes
import com.oneexpire.app.R
import com.oneexpire.app.data.AppDatabase
import com.oneexpire.app.data.Category
import com.oneexpire.app.data.Item

/** Picks an icon from what the item is called, falling back to its category's icon. */
object Icons {
    /** Icons offered when creating a category. Keys are stored in the database: do not rename. */
    val CATEGORY = linkedMapOf(
        "basket" to R.drawable.ic_basket, "pill" to R.drawable.ic_pill, "car" to R.drawable.ic_car,
        "phone" to R.drawable.ic_phone, "doc" to R.drawable.ic_doc, "shield" to R.drawable.ic_shield,
        "sparkle" to R.drawable.ic_sparkle, "repeat" to R.drawable.ic_repeat, "paw" to R.drawable.ic_paw,
        "baby" to R.drawable.ic_baby, "sofa" to R.drawable.ic_house_item, "card" to R.drawable.ic_card,
        "ticket" to R.drawable.ic_ticket, "plane" to R.drawable.ic_plane, "gift" to R.drawable.ic_gift,
        "graduation" to R.drawable.ic_graduation, "dumbbell" to R.drawable.ic_dumbbell, "key" to R.drawable.ic_key,
        "wrench" to R.drawable.ic_wrench, "box" to R.drawable.ic_box,
    )

    private class Rule(@DrawableRes val icon: Int, val category: Long, vararg words: String) {
        val regex = Regex("\\b(?:${words.joinToString("|")})(?:S|ES)?\\b")
    }

    private val RULES = listOf(
        // Most specific first: "bike insurance" shows a bike, "car insurance" a car.
        Rule(R.drawable.ic_bike, AppDatabase.CAT_VEHICLE, "BIKE", "BICYCLE", "SCOOTER", "MOTORCYCLE", "MOTORBIKE"),
        Rule(R.drawable.ic_car, AppDatabase.CAT_VEHICLE, "CAR", "PUC", "VEHICLE", "TYRE", "TIRE", "ENGINE OIL", "ROAD TAX"),
        Rule(R.drawable.ic_passport, AppDatabase.CAT_DOCUMENTS, "PASSPORT", "VISA"),
        Rule(R.drawable.ic_card, AppDatabase.CAT_DOCUMENTS, "LICEN[CS]E", "DRIVING", "CREDIT CARD", "DEBIT CARD", "ID CARD", "PERMIT"),
        Rule(R.drawable.ic_pill, AppDatabase.CAT_HEALTH, "TABLET", "CAPSULE", "MEDICINE", "PARACETAMOL", "IBUPROFEN", "SYRUP", "VITAMIN", "MG", "INHALER", "OINTMENT", "INSULIN", "ANTIBIOTIC", "RX"),
        Rule(R.drawable.ic_medkit, AppDatabase.CAT_HEALTH, "FIRST AID", "BANDAGE"),
        Rule(R.drawable.ic_shield, AppDatabase.CAT_INSURANCE, "INSURANCE", "POLICY"),
        Rule(R.drawable.ic_laptop, AppDatabase.CAT_ELECTRONICS, "LAPTOP", "NOTEBOOK PC", "COMPUTER"),
        Rule(R.drawable.ic_headphones, AppDatabase.CAT_ELECTRONICS, "HEADPHONE", "EARBUD", "EARPHONE"),
        Rule(R.drawable.ic_watch, AppDatabase.CAT_ELECTRONICS, "WATCH", "SMARTWATCH"),
        Rule(R.drawable.ic_tv, AppDatabase.CAT_ELECTRONICS, "TV", "TELEVISION", "MONITOR"),
        Rule(R.drawable.ic_phone, AppDatabase.CAT_ELECTRONICS, "PHONE", "SMARTPHONE", "WARRANTY", "CHARGER", "GALAXY"),
        Rule(R.drawable.ic_milk, AppDatabase.CAT_GROCERIES, "MILK", "YOG[H]?URT", "CURD", "CREAM", "BUTTERMILK"),
        Rule(R.drawable.ic_egg, AppDatabase.CAT_GROCERIES, "EGG"),
        Rule(R.drawable.ic_bread, AppDatabase.CAT_GROCERIES, "BREAD", "BUN", "CROISSANT", "BAGEL"),
        Rule(R.drawable.ic_meat, AppDatabase.CAT_GROCERIES, "MEAT", "BEEF", "CHICKEN", "HAM", "SAUSAGE", "BACON"),
        Rule(R.drawable.ic_fish, AppDatabase.CAT_GROCERIES, "FISH", "SALMON", "TUNA", "PRAWN"),
        Rule(R.drawable.ic_cookie, AppDatabase.CAT_GROCERIES, "COOKIE", "BISCUIT", "CHOCOLATE", "SNACK"),
        Rule(R.drawable.ic_cup, AppDatabase.CAT_GROCERIES, "JUICE", "SODA", "COLA", "DRINK"),
        Rule(R.drawable.ic_fruit, AppDatabase.CAT_GROCERIES, "APPLE", "FRUIT", "BANANA", "VEGETABLE", "SALAD"),
        Rule(R.drawable.ic_basket, AppDatabase.CAT_GROCERIES, "CHEESE", "BUTTER", "RICE", "FLOUR", "SAUCE", "INGREDIENT", "NUTRITION", "CEREAL"),
        Rule(R.drawable.ic_sparkle, AppDatabase.CAT_BEAUTY, "SUNSCREEN", "SHAMPOO", "LOTION", "SERUM", "MOISTURI[SZ]ER", "MASCARA", "LIPSTICK", "PERFUME", "DEODORANT"),
        Rule(R.drawable.ic_repeat, AppDatabase.CAT_SUBSCRIPTIONS, "SUBSCRIPTION", "MEMBERSHIP", "NETFLIX", "SPOTIFY", "DOMAIN"),
        Rule(R.drawable.ic_ticket, AppDatabase.CAT_OTHER, "TICKET", "COUPON", "VOUCHER"),
        Rule(R.drawable.ic_gift, AppDatabase.CAT_OTHER, "GIFT CARD"),
    )

    private fun match(text: String) = text.uppercase().let { t -> RULES.firstOrNull { it.regex.containsMatchIn(t) } }

    fun categoryFor(text: String): Long? = match(text)?.category

    @DrawableRes
    fun forCategory(category: Category?): Int = CATEGORY[category?.icon] ?: R.drawable.ic_box

    @DrawableRes
    fun forItem(item: Item, category: Category?): Int = match(item.name)?.icon ?: forCategory(category)
}
