package com.ahmed.mangatower.cloud

/**
 * Supabase project coordinates for MangaTower (v1.4.0), read from the
 * project's provisioning record (hidden/supabase-keys.txt, never pushed).
 *
 * The anon key is Supabase's PUBLIC client key: it is designed to ship
 * inside client apps, and every table in this project is protected by
 * own-rows row-level-security policies, so the key alone grants access to
 * nothing. There is deliberately NO service_role key anywhere in the app.
 */
object SupabaseSecrets {
    const val URL: String = "https://mtryhgjejjozzmxbrroc.supabase.co"
    const val ANON_KEY: String =
        "eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9.eyJpc3MiOiJzdXBhYmFzZSIsInJlZiI6Im10cnloZ2plampvenpteGJycm9jIiwicm9sZSI6ImFub24iLCJpYXQiOjE3OTYwNTk2MTYsImV4cCI6MjExMTYzNTYxNn0.Rqf3GDhhdgYb1TSlFaZBCYSSewyWm8xB9H5Ef3_mVbI"

    val config: SupabaseConfig get() = SupabaseConfig(URL, ANON_KEY)
}
