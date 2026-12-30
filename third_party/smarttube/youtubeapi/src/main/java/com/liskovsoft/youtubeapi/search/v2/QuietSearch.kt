package com.liskovsoft.youtubeapi.search.v2

import com.liskovsoft.googlecommon.common.helpers.RetrofitOkHttpHelper
import com.liskovsoft.mediaserviceinterfaces.data.MediaGroup

/**
 * Neon Tokyo OS: a search the box makes for itself (a game's theme), not the owner's: asked without
 * their account, and kept in no list of what was searched for. Blocks; call it off the main thread.
 */
object QuietSearch {
    private object Plain : SearchService2()

    fun search(text: String): List<MediaGroup>? = RetrofitOkHttpHelper.nobody { Plain.getSearch(text) }
}
