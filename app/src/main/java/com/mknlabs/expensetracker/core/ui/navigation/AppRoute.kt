package com.mknlabs.expensetracker.core.ui.navigation

enum class AppRoute(
    val route: String,
    val showsFixedBottomBar: Boolean
) {
    Home("home", true),
    Analytics("analytics", true),
    Budget("budget", true),
    RecurringArchive("recurring_archive", false),
    Calendar("calendar", true),
    Transactions("transactions", false),
    Settings("settings", true),
    Preferences("preferences", false),
    SecurityPrivacy("security_privacy", false),
    TransactionCardCustomize("transaction_card_customize", false),
    CategoryManagement("category_management", false),
    TagManagement("tag_management", false),
    DataManagement("data_management", false),
    About("about", false),
    ReferAFriend("refer_a_friend", false),
    NotificationSettings("notification_settings", false),
    NotificationHistory("notification_history", false),
    Profile("profile", false),
    ConnectedDevices("connected_devices", false),
    AddTransaction("add_transaction", false),
    ItemizedCalculator("itemized_calculator", false),
    Calculator("calculator", false),
    AddCategory("add_category", false),
    Goals("goals", false),
    MembershipDetails("membership_details", false),
    Paywall("paywall", false),
    Feedback("feedback", false),
    DetectedSms("detected_sms", false);

    companion object {
        fun fromRoute(route: String?): AppRoute? {
            return entries.firstOrNull { it.route == route }
        }
    }
}
