package ml.fomi.apps.coloringbook;

import android.content.Context;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.View;
import android.widget.ImageView;

/**
 * Created by buz on 17.06.16.
 * Vector Brush class
 */
public class BrushImageView extends VectorImageView implements View.OnTouchListener, VectorImageView.OnImageCommandsListener {

    private int prevSector = NO_SECTOR;

    private boolean onPush = true;

    public BrushImageView(Context context) {
        super(context);
        setOnTouchListener(this);
    }

    public BrushImageView(Context context, AttributeSet attrs) {
        super(context, attrs);
        setOnTouchListener(this);
    }

    public BrushImageView(Context context, AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        setOnTouchListener(this);
    }

    private void setFirstColorSector(int firstColorSector) {
        setSectorColor(0, firstColorSector);
    }

    private int getFirstSectorColor() {
        return getColorFromSector(0);
    }

    @Override
    public boolean onTouch(View v, MotionEvent event) {
        if (!isReady()) return true;
        int sector = getSector((ImageView) v, event.getX(), event.getY());

        int color = getColorFromSector(sector);

        if (sector > 0 && sector != prevSector) {
            int c = getFirstSectorColor();
            prevSector = sector;
            setFirstColorSector(color);
            for (int i = sector; i >= 1; i--) {
                setSectorColor(i, getColorFromSector(i-1));
            }
            setSectorColor(1, c);
            updatePicture();
        }

        if (event.getAction() == MotionEvent.ACTION_UP) {
            prevSector = NO_SECTOR;
        }

        return true;
    }

    @Override
    public int getCurrentColor() {
        onPush = true;
        return getFirstSectorColor();
    }

    void pushColor(int c) {
        if (!isReady()) return;
        if (onPush) {
            for (int i = getSizeSectors() - 1; i > 0; i--) {
                setSectorColor(i, getColorFromSector(i - 1));
            }
            onPush = false;
        }
        setFirstColorSector(c);
        updatePicture();
    }
}
