package com.mknlabs.expensetracker.di

import android.content.Context
import com.mknlabs.expensetracker.data.local.room.ExpenseTrackerDatabase
import com.mknlabs.expensetracker.data.local.room.dao.DetectedSmsNotificationDao
import com.mknlabs.expensetracker.data.local.room.dao.FundDao
import com.mknlabs.expensetracker.data.local.room.dao.NotificationHistoryDao
import com.mknlabs.expensetracker.data.local.room.dao.TagDao
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {

    @Provides
    @Singleton
    fun provideExpenseTrackerDatabase(@ApplicationContext context: Context): ExpenseTrackerDatabase {
        return ExpenseTrackerDatabase.getInstance(context)
    }

    @Provides
    fun provideTransactionDao(database: ExpenseTrackerDatabase) = database.transactionDao()

    @Provides
    fun provideCategoryDao(database: ExpenseTrackerDatabase) = database.categoryDao()

    @Provides
    fun provideBudgetDao(database: ExpenseTrackerDatabase) = database.budgetDao()

    @Provides
    fun provideRecurringRuleDao(database: ExpenseTrackerDatabase) = database.recurringRuleDao()

    @Provides
    fun provideInstallmentOccurrenceDao(database: ExpenseTrackerDatabase) = database.installmentOccurrenceDao()

    @Provides
    fun provideGoalDao(database: ExpenseTrackerDatabase) = database.goalDao()

    @Provides
    fun provideGoalFundEntryDao(database: ExpenseTrackerDatabase) = database.goalFundEntryDao()

    @Provides
    fun providePaymentMethodDao(database: ExpenseTrackerDatabase) = database.paymentMethodDao()

    @Provides
    fun provideCountryCodeDao(database: ExpenseTrackerDatabase) = database.countryCodeDao()

    @Provides
    fun provideFavoriteTransactionDao(database: ExpenseTrackerDatabase) = database.favoriteTransactionDao()

    @Provides
    fun provideDetectedSmsNotificationDao(database: ExpenseTrackerDatabase): DetectedSmsNotificationDao =
        database.detectedSmsNotificationDao()

    @Provides
    fun provideTagDao(database: ExpenseTrackerDatabase): TagDao = database.tagDao()

    @Provides
    fun provideFundDao(database: ExpenseTrackerDatabase): FundDao = database.fundDao()

    @Provides
    fun provideNotificationHistoryDao(database: ExpenseTrackerDatabase): NotificationHistoryDao =
        database.notificationHistoryDao()
}