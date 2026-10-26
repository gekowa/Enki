package com.enki.app.ui.history

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.enki.app.R
import com.enki.app.data.DailyResultRow
import com.enki.app.databinding.ItemDailyResultBinding

/** Renders one immutable day: Unicode stars plus the exact fraction; incomplete days show “—” and “未完成”. */
class HistoryAdapter : ListAdapter<DailyResultRow, HistoryAdapter.RowViewHolder>(DIFF) {
    class RowViewHolder(val binding: ItemDailyResultBinding) : RecyclerView.ViewHolder(binding.root)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RowViewHolder =
        RowViewHolder(ItemDailyResultBinding.inflate(LayoutInflater.from(parent.context), parent, false))

    override fun onBindViewHolder(holder: RowViewHolder, position: Int) {
        val row = getItem(position)
        val binding = holder.binding
        val context = binding.root.context
        val stars = row.stars
        val correct = row.correctCount
        val planned = row.plannedCount
        val percentage = row.percentage
        if (stars == null || correct == null || planned == null || percentage == null) {
            binding.itemDate.text = row.localDate.toString()
            binding.itemStars.text = context.getString(R.string.study_verdict_unanswered)
            binding.itemScore.text = context.getString(R.string.history_incomplete)
            binding.root.contentDescription =
                context.getString(R.string.history_row_content_incomplete, row.localDate.toString())
        } else {
            binding.itemDate.text = row.localDate.toString()
            binding.itemStars.text = "★".repeat(stars) + "☆".repeat(5 - stars)
            binding.itemScore.text =
                context.getString(R.string.history_score_format, correct, planned, percentage)
            binding.root.contentDescription = context.getString(
                R.string.history_row_content_completed,
                row.localDate.toString(),
                correct,
                planned,
                percentage,
                stars,
            )
        }
    }

    private companion object {
        val DIFF = object : DiffUtil.ItemCallback<DailyResultRow>() {
            override fun areItemsTheSame(oldItem: DailyResultRow, newItem: DailyResultRow) =
                oldItem.localDate == newItem.localDate

            override fun areContentsTheSame(oldItem: DailyResultRow, newItem: DailyResultRow) =
                oldItem == newItem
        }
    }
}
