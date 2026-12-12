package com.example.mangaviewer

import android.content.Context
import android.content.Intent
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.AuthorizationResult
import com.google.android.gms.auth.api.identity.ClearTokenRequest
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.Scope
import com.google.android.gms.tasks.Tasks
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Interceptor
import okhttp3.Request
import okhttp3.Response
import java.io.IOException
import java.util.concurrent.ExecutionException
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** ユーザーの操作(再ログイン)が必要 */
class AuthRequiredException : IOException("Googleへの再ログインが必要です")

class DriveAuth(context: Context) {
    private val client = Identity.getAuthorizationClient(context.applicationContext)
    private val request = AuthorizationRequest.builder()
        .setRequestedScopes(listOf(Scope("https://www.googleapis.com/auth/drive.readonly")))
        .build()

    @Volatile
    private var token: String? = null

    suspend fun authorize(): AuthorizationResult = suspendCancellableCoroutine { cont ->
        client.authorize(request)
            .addOnSuccessListener {
                if (!it.hasResolution()) token = it.accessToken
                cont.resume(it)
            }
            .addOnFailureListener { cont.resumeWithException(it) }
    }

    /** 同意画面から戻ってきた結果を受け取る */
    fun acceptResult(data: Intent?) {
        token = client.getAuthorizationResultFromIntent(data).accessToken
    }

    /** 通信スレッド専用。メインスレッドから呼ばないこと */
    @Synchronized
    fun blockingToken(): String {
        token?.let { return it }
        val result = try {
            Tasks.await(client.authorize(request))
        } catch (e: ExecutionException) {
            throw IOException("認証に失敗しました: ${e.cause?.message}", e)
        }
        if (result.hasResolution()) throw AuthRequiredException()
        return result.accessToken?.also { token = it } ?: throw AuthRequiredException()
    }

    /** 期限切れトークンを破棄する */
    @Synchronized
    fun invalidate(expired: String) {
        if (token == expired) token = null
        try {
            Tasks.await(client.clearToken(ClearTokenRequest.builder().setToken(expired).build()))
        } catch (e: ExecutionException) {
            throw IOException("トークンを更新できません: ${e.cause?.message}", e)
        }
    }
}

/** googleapis.com へのリクエストにトークンを付け、401なら一度だけ取り直す */
class DriveAuthInterceptor(private val auth: DriveAuth) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val original = chain.request()
        if (original.url.host != "www.googleapis.com") return chain.proceed(original)

        val token = auth.blockingToken()
        val response = chain.proceed(original.withToken(token))
        if (response.code != 401) return response

        response.close()
        auth.invalidate(token)
        return chain.proceed(original.withToken(auth.blockingToken()))
    }

    private fun Request.withToken(token: String) =
        newBuilder().header("Authorization", "Bearer $token").build()
}
