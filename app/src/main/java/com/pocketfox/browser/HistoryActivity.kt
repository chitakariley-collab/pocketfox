package com.pocketfox.browser

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.text.format.DateUtils
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.EditText
import android.widget.ListView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import com.google.android.material.dialog.MaterialAlertDialogBuilder

class HistoryActivity : AppCompatActivity() {

    private var items: List<HistoryStore.Entry> = emptyList()
    private lateinit var search: EditText
    private lateinit var list: ListView
    private lateinit var empty: View

    private val adapter = object : BaseAdapter() {
        override fun getCount() = items.size
        override fun getItem(position: Int) = items[position]
        override fun getItemId(position: Int) = items[position].id

        override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
            val v = convertView ?: LayoutInflater.from(this@HistoryActivity)
                .inflate(R.layout.item_history, parent, false)
            val e = items[position]
            val host = try { Uri.parse(e.url).host?.removePrefix("www.") } catch (x: Exception) { null }
            v.findViewById<TextView>(R.id.rowTitle).text = e.title.ifBlank { host ?: e.url }
            val whenText = DateUtils.formatDateTime(
                this@HistoryActivity, e.visited,
                DateUtils.FORMAT_SHOW_TIME or DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_ABBREV_MONTH
            )
            v.findViewById<TextView>(R.id.rowSub).text = (host ?: e.url) + "  \u00B7  " + whenText
            v.findViewById<View>(R.id.btnDelete).setOnClickListener {
                HistoryStore.delete(this@HistoryActivity, e.id)
                reload()
            }
            return v
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_history)
        findViewById<TextView>(R.id.headerTitle).text = "History"
        findViewById<View>(R.id.btnBack).setOnClickListener { finish() }
        search = findViewById(R.id.searchBox)
        list = findViewById(R.id.historyList)
        empty = findViewById(R.id.emptyText)
        list.adapter = adapter

        list.setOnItemClickListener { _, _, position, _ ->
            setResult(RESULT_OK, Intent().putExtra("url", items[position].url))
            finish()
        }
        search.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) = reload()
        })
        findViewById<View>(R.id.btnClearAll).setOnClickListener {
            MaterialAlertDialogBuilder(this)
                .setTitle("Clear all history?")
                .setMessage("This removes every page from your history on this phone.")
                .setPositiveButton("Clear") { _, _ ->
                    HistoryStore.clear(this)
                    reload()
                }
                .setNegativeButton("Cancel", null)
                .show()
        }
        reload()
    }

    private fun reload() {
        items = HistoryStore.search(this, search.text.toString())
        adapter.notifyDataSetChanged()
        empty.visibility = if (items.isEmpty()) View.VISIBLE else View.GONE
    }
}
