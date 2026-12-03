@file:JvmName("ProptasticKotlin")

package io.proptastic

import kotlin.reflect.KProperty1

/**
 * This domain with a data class's [property] drawn from [domain], wherever its class is drawn,
 * however deep: `any(Order::class.java).with(Line::quantity, integers().atLeast(1))`. Kotlin's
 * form of the library's `.with(Line::quantity, …)`, which names a record's accessor: a data
 * class's property is named by Kotlin itself, so a renamed property breaks at compile time
 * (decision 44). A property the type never holds is refused.
 */
public inline fun <T : Any, reified R : Any, C : Any> AnyDomain<T>.with(
    property: KProperty1<R, C>,
    domain: Domain<out C>,
): AnyDomain<T> = withProperty(this, R::class.java, property.name, domain)

/** The library's way in, kept off its public API. */
@PublishedApi
internal fun <T : Any> withProperty(
    on: AnyDomain<T>,
    owner: Class<*>,
    property: String,
    domain: Domain<*>,
): AnyDomain<T> = on.withProperty(owner, property, domain)
