package io.seekerpulse.app.alerts

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import io.seekerpulse.app.data.CoinGeckoClient
import io.seekerpulse.app.domain.TokenSafetyScorer
import java.util.concurrent.Executors

class PriceAlertJobService : JobService() {
    private val executor = Executors.newSingleThreadExecutor()

    override fun onStartJob(params: JobParameters?): Boolean {
        val appCtx = applicationContext
        executor.execute {
            try {
                val proxy = AlertRepository.loadProxyUrl(appCtx)
                val rules = AlertRepository.loadRules(appCtx).filter { it.enabled }
                for ((idx, rule) in rules.withIndex()) {
                    val mkt = CoinGeckoClient.fetchTokenMarket(rule.mint, proxy)
                    if (!mkt.isFallback && TokenSafetyScorer.isTriggered(rule, mkt.priceUsd, mkt.totalLiquidityUsd)) {
                        AlertNotificationHelper.sendAlertNotification(
                            context = appCtx,
                            notificationId = 4100 + idx,
                            title = "${rule.symbol}: ${rule.condition.label}",
                            body = "Spot $${"%.6f".format(mkt.priceUsd)} | Pool TVL $${"%.0f".format(mkt.totalLiquidityUsd)}",
                            mint = rule.mint,
                        )
                    }
                }
            } finally {
                jobFinished(params, false)
            }
        }
        return true
    }

    override fun onStopJob(params: JobParameters?): Boolean = false

    companion object {
        private const val JOB_ID = 9001

        fun schedulePeriodic(context: Context) {
            val scheduler = context.getSystemService(Context.JOB_SCHEDULER_SERVICE) as JobScheduler
            val info = JobInfo.Builder(
                JOB_ID,
                ComponentName(context, PriceAlertJobService::class.java),
            )
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                .setPeriodic(15 * 60 * 1000L)
                .setPersisted(false)
                .build()
            scheduler.schedule(info)
        }
    }
}
