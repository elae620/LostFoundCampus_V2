package com.example.lostfoundcampus_v2.database;

import com.example.lostfoundcampus_v2.models.Announcement;
import com.example.lostfoundcampus_v2.models.AuthSession;
import com.example.lostfoundcampus_v2.models.Conversation;
import com.example.lostfoundcampus_v2.models.Match;
import com.example.lostfoundcampus_v2.models.Message;
import com.example.lostfoundcampus_v2.models.PhotoAnalysis;
import com.example.lostfoundcampus_v2.models.User;

import java.util.List;
import java.util.Map;

import okhttp3.RequestBody;
import okhttp3.ResponseBody;
import retrofit2.Call;
import retrofit2.http.Body;
import retrofit2.http.DELETE;
import retrofit2.http.GET;
import retrofit2.http.Header;
import retrofit2.http.Headers;
import retrofit2.http.PATCH;
import retrofit2.http.POST;
import retrofit2.http.PUT;
import retrofit2.http.Path;
import retrofit2.http.Query;
import retrofit2.http.QueryMap;

/**
 * Toutes les routes Supabase utilisées par l'app, dans une seule interface Retrofit.
 * - auth/v1/    : comptes (Supabase Auth)
 * - rest/v1/    : tables et fonctions SQL (PostgREST, règles RLS appliquées avec le jeton)
 * - storage/v1/ : photos (Supabase Storage)
 */
public interface SupabaseApi {

    // ---------------------------------------------------------------- Comptes (Auth)
    @POST("auth/v1/signup")
    Call<AuthSession> signUp(@Body Map<String, Object> body);

    @POST("auth/v1/token?grant_type=password")
    Call<AuthSession> signIn(@Body Map<String, Object> body);

    @POST("auth/v1/token?grant_type=refresh_token")
    Call<AuthSession> refresh(@Body Map<String, Object> body);

    /** Envoie l'e-mail contenant le code de réinitialisation. */
    @POST("auth/v1/recover")
    Call<Void> recover(@Body Map<String, Object> body);

    /** Vérifie le code de réinitialisation et ouvre une session. */
    @POST("auth/v1/verify")
    Call<AuthSession> verify(@Body Map<String, Object> body);

    @PUT("auth/v1/user")
    Call<Void> updateUser(@Header("Authorization") String bearer, @Body Map<String, Object> body);

    @POST("auth/v1/logout")
    Call<Void> logout(@Header("Authorization") String bearer);

    // ---------------------------------------------------------------- Annonces
    @GET("rest/v1/announcements")
    Call<List<Announcement>> announcements(@QueryMap Map<String, String> query);

    /** Upsert sur l'id choisi par l'app : renvoyer la même annonce ne crée pas de doublon. */
    @Headers("Prefer: return=representation,resolution=merge-duplicates")
    @POST("rest/v1/announcements")
    Call<List<Announcement>> insertAnnouncement(@Body Map<String, Object> body);

    @Headers("Prefer: return=representation")
    @PATCH("rest/v1/announcements")
    Call<List<Announcement>> updateAnnouncement(@Query("id") String idFilter, @Body Map<String, Object> body);

    // ---------------------------------------------------------------- Analyses IA des photos
    @GET("rest/v1/photo_analyses")
    Call<List<PhotoAnalysis>> analyses(@Query("announcement_id") String filter, @Query("order") String order);

    @POST("rest/v1/photo_analyses")
    Call<Void> insertAnalyses(@Body List<Map<String, Object>> rows);

    @DELETE("rest/v1/photo_analyses")
    Call<Void> deleteAnalyses(@Query("announcement_id") String filter);

    // ---------------------------------------------------------------- Profils
    @GET("rest/v1/profiles")
    Call<List<User>> profiles(@Query("id") String idFilter);

    @Headers("Prefer: return=representation")
    @PATCH("rest/v1/profiles")
    Call<List<User>> updateProfile(@Query("id") String idFilter, @Body Map<String, Object> body);

    // ---------------------------------------------------------------- Messagerie
    @POST("rest/v1/rpc/open_conversation")
    Call<String> openConversation(@Body Map<String, Object> body);

    @POST("rest/v1/rpc/my_conversations")
    Call<List<Conversation>> myConversations(@Body Map<String, Object> body);

    @POST("rest/v1/rpc/mark_conversation_read")
    Call<Void> markConversationRead(@Body Map<String, Object> body);

    @GET("rest/v1/messages")
    Call<List<Message>> messages(@QueryMap Map<String, String> query);

    @Headers("Prefer: return=representation")
    @POST("rest/v1/messages")
    Call<List<Message>> sendMessage(@Body Map<String, Object> body);

    // ---------------------------------------------------------------- Correspondances
    @POST("rest/v1/rpc/match_candidates")
    Call<List<Match>> matchCandidates(@Body Map<String, Object> body);

    // ---------------------------------------------------------------- Photos (Storage)
    @POST("storage/v1/object/{bucket}/{path}")
    Call<ResponseBody> upload(@Path("bucket") String bucket,
                              @Path(value = "path", encoded = true) String path,
                              @Header("x-upsert") String upsert,
                              @Body RequestBody body);

    @DELETE("storage/v1/object/{bucket}/{path}")
    Call<ResponseBody> delete(@Path("bucket") String bucket,
                              @Path(value = "path", encoded = true) String path);
}
