package io.captain.tools.ui.studio

import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import androidx.lifecycle.ViewModelProvider
import androidx.recyclerview.widget.GridLayoutManager
import io.captain.tools.databinding.FragmentStudioPaneBinding
import io.captain.tools.model.FileModel
import java.util.ArrayList

class StudioFragment : Fragment() {

    private var _binding: FragmentStudioPaneBinding? = null
    private val binding get() = _binding!!
    private lateinit var viewModel: StudioViewModel
    private var isImages: Boolean = true
    private var studioAdapter: StudioAdapter? = null

    private var scaleDetector: android.view.ScaleGestureDetector? = null
    private var spanCount = 3

    private var isDragSelecting = false
    private var dragStartPos = -1
    private var lastDragPos = -1
    private var dragBaseSelectedPaths = HashSet<String>()
    private var dragInitialSelectedState = false

    companion object {
        fun newInstance(isImages: Boolean): StudioFragment {
            val fragment = StudioFragment()
            val args = Bundle()
            args.putBoolean("is_images", isImages)
            fragment.arguments = args
            return fragment
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        isImages = arguments?.getBoolean("is_images", true) ?: true
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentStudioPaneBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        viewModel = ViewModelProvider(requireActivity())[StudioViewModel::class.java]
        
        setupRecyclerView()
        setupDragAndPinchGestures()
        setupScrollBehavior()
        observeViewModel()
        
        binding.swipeRefresh.setOnRefreshListener {
            viewModel.loadMedia(if (isImages) StudioViewModel.MediaType.IMAGES else StudioViewModel.MediaType.VIDEOS)
        }

        if (isImages) {
            if (viewModel.images.value == null || viewModel.images.value!!.isEmpty()) {
                viewModel.loadMedia(StudioViewModel.MediaType.IMAGES)
            }
        } else {
            if (viewModel.videos.value == null || viewModel.videos.value!!.isEmpty()) {
                viewModel.loadMedia(StudioViewModel.MediaType.VIDEOS)
            }
        }
    }

    private fun setupScrollBehavior() {
        binding.recyclerView.addOnScrollListener(object : androidx.recyclerview.widget.RecyclerView.OnScrollListener() {
            override fun onScrolled(recyclerView: androidx.recyclerview.widget.RecyclerView, dx: Int, dy: Int) {
                val activity = activity as? StudioActivity ?: return
                val fab = activity.findViewById<View>(io.captain.tools.R.id.fabToggleContainer) ?: return
                
                if (dy > 10 && fab.visibility == View.VISIBLE) {
                    fab.animate().alpha(0f).translationY(fab.height.toFloat()).setDuration(200).withEndAction { 
                        fab.visibility = View.GONE 
                    }
                } else if (dy < -10 && fab.visibility != View.VISIBLE) {
                    fab.visibility = View.VISIBLE
                    fab.animate().alpha(1f).translationY(0f).setDuration(200).start()
                }
            }
        })
    }

    private fun setupDragAndPinchGestures() {
        scaleDetector = android.view.ScaleGestureDetector(requireContext(), object : android.view.ScaleGestureDetector.SimpleOnScaleGestureListener() {
            private var lastScaleTime = 0L

            override fun onScale(detector: android.view.ScaleGestureDetector): Boolean {
                val scaleFactor = detector.scaleFactor
                val currentTime = System.currentTimeMillis()
                
                if (currentTime - lastScaleTime > 150) { 
                    if (scaleFactor > 1.15f && spanCount > 2) {
                        spanCount--
                        updateGrid()
                        lastScaleTime = currentTime
                        return true
                    } else if (scaleFactor < 0.85f && spanCount < 6) {
                        spanCount++
                        updateGrid()
                        lastScaleTime = currentTime
                        return true
                    }
                }
                return false
            }
        })

        binding.recyclerView.addOnItemTouchListener(object : androidx.recyclerview.widget.RecyclerView.OnItemTouchListener {
            override fun onInterceptTouchEvent(rv: androidx.recyclerview.widget.RecyclerView, e: android.view.MotionEvent): Boolean {
                if (e.pointerCount > 1) {
                    scaleDetector?.onTouchEvent(e)
                    return false
                }
                if (isDragSelecting) {
                    when (e.actionMasked) {
                        android.view.MotionEvent.ACTION_MOVE -> {
                            handleDragSelect(rv, e.x, e.y)
                            return true
                        }
                        android.view.MotionEvent.ACTION_UP, android.view.MotionEvent.ACTION_CANCEL -> {
                            stopDragSelection()
                            return true
                        }
                    }
                }
                return false
            }

            override fun onTouchEvent(rv: androidx.recyclerview.widget.RecyclerView, e: android.view.MotionEvent) {
                if (e.pointerCount > 1) {
                    scaleDetector?.onTouchEvent(e)
                    return
                }
                if (isDragSelecting) {
                    when (e.actionMasked) {
                        android.view.MotionEvent.ACTION_MOVE -> handleDragSelect(rv, e.x, e.y)
                        android.view.MotionEvent.ACTION_UP, android.view.MotionEvent.ACTION_CANCEL -> stopDragSelection()
                    }
                }
            }

            override fun onRequestDisallowInterceptTouchEvent(disallowIntercept: Boolean) {}
        })
    }

    private fun updateGrid() {
        val layoutManager = binding.recyclerView.layoutManager as? GridLayoutManager ?: return
        layoutManager.spanCount = spanCount
        studioAdapter?.notifyItemRangeChanged(0, studioAdapter?.itemCount ?: 0)
    }

    private fun setupRecyclerView() {
        val layoutManager = GridLayoutManager(requireContext(), spanCount)
        binding.recyclerView.layoutManager = layoutManager
        
        val spacing = resources.getDimensionPixelSize(io.captain.tools.R.dimen.grid_spacing)
        binding.recyclerView.addItemDecoration(object : androidx.recyclerview.widget.RecyclerView.ItemDecoration() {
            override fun getItemOffsets(outRect: android.graphics.Rect, view: View, parent: androidx.recyclerview.widget.RecyclerView, state: androidx.recyclerview.widget.RecyclerView.State) {
                outRect.set(spacing, spacing, spacing, spacing)
            }
        })
        
        studioAdapter = StudioAdapter(
            emptyList(),
            object : StudioAdapter.OnItemClickListener {
                override fun onItemClick(item: FileModel, position: Int, view: View) {
                    if ((viewModel.selectionCount.value ?: 0) > 0) {
                        viewModel.toggleSelection(item.path)
                        return
                    }
                    val isVideo = item.path.endsWith(".mp4", true) || 
                                  item.path.endsWith(".mkv", true) || 
                                  item.path.endsWith(".3gp", true) ||
                                  item.path.endsWith(".webm", true)
                    
                    if (isVideo) {
                        val videoList = viewModel.videos.value?.map { it.path } ?: emptyList()
                        val intent = Intent(requireContext(), io.captain.tools.ui.common.VideoViewerActivity::class.java).apply {
                            putStringArrayListExtra("video_list", ArrayList(videoList))
                            putExtra("current_index", position)
                        }
                        startActivity(intent)
                    } else {
                        val allImages = viewModel.images.value?.map { it.path } ?: listOf(item.path)
                        val intent = Intent(requireContext(), io.captain.tools.ui.common.ImageViewerActivity::class.java).apply {
                            putStringArrayListExtra("image_list", ArrayList(allImages))
                            putExtra("start_index", position)
                            putExtra("transition_name", "media_${item.path}")
                        }
                        startActivity(intent)
                    }
                }

                override fun onItemLongClick(item: FileModel, position: Int) {
                    startDragSelection(position)
                }
            }
        )
        binding.recyclerView.adapter = studioAdapter
    }

    private fun startDragSelection(position: Int) {
        if (position == androidx.recyclerview.widget.RecyclerView.NO_POSITION) return
        isDragSelecting = true
        binding.swipeRefresh.isEnabled = false
        dragStartPos = position
        lastDragPos = position
        dragBaseSelectedPaths = HashSet(viewModel.getSelectedPaths())
        val list = if (isImages) viewModel.images.value else viewModel.videos.value
        dragInitialSelectedState = if (list != null && position in list.indices) {
            viewModel.isSelected(list[position].path)
        } else false

        viewModel.updateDragRange(dragStartPos, position, dragBaseSelectedPaths, dragInitialSelectedState, isImages)
    }

    private fun stopDragSelection() {
        isDragSelecting = false
        dragStartPos = -1
        lastDragPos = -1
        dragBaseSelectedPaths.clear()
        val isSelectionActive = (viewModel.selectedPathsLiveData.value?.size ?: 0) > 0
        binding.swipeRefresh.isEnabled = !isSelectionActive
    }

    private fun handleDragSelect(rv: androidx.recyclerview.widget.RecyclerView, x: Float, y: Float) {
        val viewUnder = rv.findChildViewUnder(x, y) ?: return
        val currentPos = rv.getChildAdapterPosition(viewUnder)
        if (currentPos != androidx.recyclerview.widget.RecyclerView.NO_POSITION && currentPos != lastDragPos) {
            lastDragPos = currentPos
            viewModel.updateDragRange(dragStartPos, currentPos, dragBaseSelectedPaths, dragInitialSelectedState, isImages)
            rv.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK)
        }
    }

    private fun observeViewModel() {
        val liveData = if (isImages) viewModel.images else viewModel.videos
        liveData.observe(viewLifecycleOwner) { list ->
            binding.swipeRefresh.isRefreshing = false
            studioAdapter?.updateItems(list)
            binding.layoutEmpty.visibility = if (list.isEmpty()) View.VISIBLE else View.GONE
        }
        
        viewModel.isLoading.observe(viewLifecycleOwner) { loading ->
            binding.swipeRefresh.isRefreshing = loading
        }

        viewModel.selectedPathsLiveData.observe(viewLifecycleOwner) { selectedSet ->
            studioAdapter?.updateSelection(selectedSet)
            binding.swipeRefresh.isEnabled = selectedSet.isEmpty() && !isDragSelecting
        }

        val albumsLiveData = if (isImages) viewModel.imageAlbums else viewModel.videoAlbums
        albumsLiveData.observe(viewLifecycleOwner) { albums ->
            renderAlbumChips(albums)
        }
    }

    private fun renderAlbumChips(albums: List<StudioViewModel.AlbumSummary>) {
        if (albums.size <= 1) {
            binding.albumsScrollView.visibility = View.GONE
            return
        }

        binding.albumsScrollView.visibility = View.VISIBLE
        val chipGroup = binding.chipGroupAlbums
        chipGroup.removeAllViews()

        val selectedAlbum = if (isImages) viewModel.selectedImageAlbum.value else viewModel.selectedVideoAlbum.value

        val allChip = createAlbumChip(getString(io.captain.tools.R.string.all_albums), null, selectedAlbum == null)
        chipGroup.addView(allChip)

        albums.forEach { album ->
            val label = "${album.name} (${album.count})"
            val chip = createAlbumChip(label, album.name, selectedAlbum == album.name)
            chipGroup.addView(chip)
        }
    }

    private fun createAlbumChip(text: String, albumKey: String?, isChecked: Boolean): com.google.android.material.chip.Chip {
        return com.google.android.material.chip.Chip(requireContext()).apply {
            this.text = text
            this.isCheckable = true
            this.isChecked = isChecked
            setTextColor(android.graphics.Color.WHITE)
            chipBackgroundColor = android.content.res.ColorStateList(
                arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()),
                intArrayOf(android.graphics.Color.parseColor("#3B82F6"), android.graphics.Color.parseColor("#1E222A"))
            )
            chipStrokeWidth = 1f
            chipStrokeColor = android.content.res.ColorStateList.valueOf(android.graphics.Color.parseColor("#33FFFFFF"))
            setOnClickListener {
                viewModel.setSelectedAlbum(isImages, albumKey)
            }
        }
    }

    fun clearSelection() {
        studioAdapter?.clearSelection()
    }

    fun refreshAdapter() {
        studioAdapter?.notifyDataSetChanged()
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
