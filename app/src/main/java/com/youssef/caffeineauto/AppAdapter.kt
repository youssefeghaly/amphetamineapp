package com.youssef.caffeineauto

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.youssef.caffeineauto.databinding.ItemAppBinding

class AppAdapter(
    private val onClick: (AppEntry) -> Unit
) : ListAdapter<AppEntry, AppAdapter.Holder>(DIFF) {

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
        val binding = ItemAppBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return Holder(binding)
    }

    override fun onBindViewHolder(holder: Holder, position: Int) {
        val item = getItem(position)
        with(holder.binding) {
            appIcon.setImageDrawable(item.icon)
            appName.text = item.label
            appPackage.text = item.packageName
            appCheck.isChecked = item.selected
            root.contentDescription = root.context.getString(
                if (item.selected) R.string.app_row_selected else R.string.app_row_not_selected,
                item.label
            )
            root.setOnClickListener { onClick(item) }
        }
    }

    class Holder(val binding: ItemAppBinding) : RecyclerView.ViewHolder(binding.root)

    private companion object {
        val DIFF = object : DiffUtil.ItemCallback<AppEntry>() {
            override fun areItemsTheSame(oldItem: AppEntry, newItem: AppEntry): Boolean =
                oldItem.packageName == newItem.packageName

            override fun areContentsTheSame(oldItem: AppEntry, newItem: AppEntry): Boolean =
                oldItem == newItem
        }
    }
}
