package tn.taxistes.android

import android.content.Context
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import retrofit2.converter.scalars.ScalarsConverterFactory
import tn.taxistes.android.data.IncidentTypes
import tn.taxistes.android.data.Outbox
import tn.taxistes.android.data.RecentTaxis
import tn.taxistes.android.data.RightsStore
import tn.taxistes.android.data.Settings
import tn.taxistes.android.geo.Gazetteer
import tn.taxistes.android.identity.Session
import tn.taxistes.android.integrity.FakeIntegrityTokens
import tn.taxistes.android.integrity.IntegrityTokens
import tn.taxistes.android.integrity.PlayIntegrityTokens
import tn.taxistes.android.net.Attestation
import tn.taxistes.android.net.apiJson
import tn.taxistes.android.net.Bearer
import tn.taxistes.android.net.CommonHeaders
import tn.taxistes.android.ui.AppLanguage
import tn.taxistes.api.apis.AreasApi
import tn.taxistes.api.apis.AuthApi
import tn.taxistes.api.apis.HelpApi
import tn.taxistes.api.apis.MeApi
import tn.taxistes.api.apis.MyReportsApi
import tn.taxistes.api.apis.ReportsApi
import tn.taxistes.api.apis.TaxisApi
import tn.taxistes.api.apis.TaxonomyApi
import java.util.concurrent.TimeUnit

/** Hand-wired dependencies; small enough that a DI framework would add more than it saves. */
class AppContainer(context: Context) {

    val appContext: Context = context.applicationContext
    val baseUrl: String = BuildConfig.API_BASE_URL
    val settings = Settings(context)

    val integrity: IntegrityTokens =
        if (BuildConfig.FAKE_INTEGRITY) FakeIntegrityTokens else PlayIntegrityTokens(context, BuildConfig.CLOUD_PROJECT_NUMBER)

    /** Shared base: headers only. Used as is for `/auth` and the raw map/gazetteer downloads. */
    val http: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .addInterceptor(CommonHeaders(installId = { settings.installId }, language = { AppLanguage.current() }))
        .build()

    private fun retrofit(client: OkHttpClient): Retrofit = Retrofit.Builder()
        .baseUrl(baseUrl)
        .client(client)
        .addConverterFactory(ScalarsConverterFactory.create())
        .addConverterFactory(apiJson.asConverterFactory("application/json".toMediaType()))
        .build()

    private val authRetrofit = retrofit(http.newBuilder().addInterceptor(Attestation(integrity)).build())
    val authApi: AuthApi = authRetrofit.create(AuthApi::class.java)

    val session: Session = Session(context, authApi) { meApi }

    private val apiRetrofit = retrofit(
        http.newBuilder().addInterceptor(Bearer(session)).addInterceptor(Attestation(integrity)).build(),
    )
    val meApi: MeApi = apiRetrofit.create(MeApi::class.java)
    val myReportsApi: MyReportsApi = apiRetrofit.create(MyReportsApi::class.java)
    val reportsApi: ReportsApi = apiRetrofit.create(ReportsApi::class.java)
    val taxisApi: TaxisApi = apiRetrofit.create(TaxisApi::class.java)
    val taxonomyApi: TaxonomyApi = apiRetrofit.create(TaxonomyApi::class.java)
    val areasApi: AreasApi = apiRetrofit.create(AreasApi::class.java)
    val helpApi: HelpApi = apiRetrofit.create(HelpApi::class.java)

    val gazetteer = Gazetteer(context, http, baseUrl)
    val recentTaxis = RecentTaxis(context)
    val outbox = Outbox(context)
    val incidentTypes = IncidentTypes(taxonomyApi) { AppLanguage.current() }
    val rights = RightsStore(context, helpApi) { AppLanguage.current() }
}
