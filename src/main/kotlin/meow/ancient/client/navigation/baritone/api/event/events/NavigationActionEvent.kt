package meow.ancient.client.navigation.baritone.api.event.events

data class NavigationActionEvent(val action: String, val accepted: Boolean, val reason: String?)
