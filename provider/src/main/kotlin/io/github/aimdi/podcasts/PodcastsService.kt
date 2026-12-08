package io.github.aimdi.podcasts

import com.mochyy.mochymusic.module.AccountState
import com.mochyy.mochymusic.module.ItemListModule
import com.mochyy.mochymusic.module.MetadataModule
import com.mochyy.mochymusic.module.ModuleChoice
import com.mochyy.mochymusic.module.ModuleFeature
import com.mochyy.mochymusic.module.ModuleFields
import com.mochyy.mochymusic.module.ModuleHost
import com.mochyy.mochymusic.module.ModuleInfo
import com.mochyy.mochymusic.module.ServiceIntegrationModule
import com.mochyy.mochymusic.module.SignInSpec
import com.mochyy.mochymusic.module.SourceModule

/**
 * What Mochy loads from the pack: Podcasts next to your music, and the place its episodes play from. It is everything
 * [PodcastsModule] is except a catalog, on purpose.
 *
 * Mochy takes the first catalog in its module list as the catalog for the whole app, and it keeps that list in the
 * order of the stream list. Its stream walk stops at the catalog, so a source further down is never asked for a song:
 * Podcasts has to sit above YouTube Music there for an episode YouTube doesn't have to play. Were Podcasts a catalog,
 * putting it there would also make it the whole app's catalog, and music would be gone from Search and Home.
 * Not being one, it can sit at the top of the stream list, and a song that isn't an episode passes it in an instant.
 */
class PodcastsService internal constructor(internal val core: PodcastsModule) :
    ServiceIntegrationModule by core,
    SourceModule by core,
    MetadataModule by core,
    ModuleFields by core,
    ItemListModule by core {

    constructor() : this(PodcastsModule())

    override val info: ModuleInfo get() = core.info

    override val adds: Set<ModuleFeature> get() = core.adds - ModuleFeature.Catalog

    override fun attach(host: ModuleHost) = core.attach(host)

    override val signIn: SignInSpec? get() = core.signIn

    override fun accountState(): AccountState = core.accountState()

    override fun onSignInHeader(name: String, value: String, url: String): Boolean = core.onSignInHeader(name, value, url)

    override suspend fun verifyAccount(): AccountState = core.verifyAccount()

    override fun signOut() = core.signOut()

    override val choices: List<ModuleChoice> get() = core.choices
}
