package io.captain.tools.ui.editor.adapter

import androidx.fragment.app.Fragment
import androidx.fragment.app.FragmentActivity
import androidx.viewpager2.adapter.FragmentStateAdapter
import io.captain.tools.ui.editor.EditorFragment
import io.captain.tools.ui.editor.model.EditorTabModel

class EditorTabAdapter(
    activity: FragmentActivity,
    private var tabs: List<EditorTabModel>
) : FragmentStateAdapter(activity) {

    fun updateTabs(newTabs: List<EditorTabModel>) {
        tabs = newTabs
        notifyDataSetChanged()
    }

    override fun getItemCount(): Int = tabs.size

    override fun createFragment(position: Int): Fragment {
        return EditorFragment.newInstance(tabs[position].id)
    }

    override fun getItemId(position: Int): Long {
        return tabs[position].id.hashCode().toLong()
    }

    override fun containsItem(itemId: Long): Boolean {
        return tabs.any { it.id.hashCode().toLong() == itemId }
    }
}