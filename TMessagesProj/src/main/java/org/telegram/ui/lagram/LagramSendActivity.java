package org.telegram.ui.lagram;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.RectF;
import android.text.InputFilter;
import android.text.Layout;
import android.view.Gravity;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.LinearLayout;

import org.telegram.messenger.MessageObject;
import org.telegram.messenger.R;
import org.telegram.messenger.UserConfig;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Cells.ChatMessageCell;
import org.telegram.ui.Components.UItem;
import org.telegram.ui.Components.UniversalAdapter;
import org.telegram.ui.Components.blur3.drawable.LagramMotion.FrameClock;
import org.telegram.ui.Components.blur3.drawable.PearlV4;

import java.util.ArrayList;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.ui.lagram.SendMotion.*;

public final class LagramSendActivity extends LagramUniversalSettingsFragment {
    static final String[] names = {"Automático", "Avioncito", "Ola", "Estela", "Original", "Sin animación"};
    private Preview preview;
    private final SendMotion sequence = new SendMotion();

    @Override protected CharSequence getTitle() { return "Animación de envío"; }

    @Override protected void fillItems(ArrayList<UItem> items, UniversalAdapter adapter) {
        if (preview == null) preview = new Preview(getContext());
        items.add(UItem.asCustom(preview));
        items.add(UItem.asShadow("Prueba local. El avión reproduce el efecto sin enviar mensajes."));
        int selected = SendFlight.choice();
        for (int i = AUTO; i <= OFF; i++) {
            String label = i == AUTO ? "Alterna Avioncito, Ola y Estela" :
                    i == OFF ? "" : duration(i) + " ms";
            items.add(UItem.asRadio(10 + i, names[i], label).setChecked(selected == i));
        }
    }

    @Override protected boolean onLongClick(UItem item, View view, int position, float x, float y) {
        return false;
    }

    @Override protected void onClick(UItem item, View view, int position, float x, float y) {
        int style = item.id - 10;
        if (style < AUTO || style > OFF) return;
        SendFlight.choose(style);
        listView.adapter.update(false);
        listView.scrollToPosition(0);
        preview.post(preview.play);
    }

    @Override public void onPause() {
        if (preview != null) preview.stop();
        super.onPause();
    }

    @Override public void onFragmentDestroy() {
        if (preview != null) preview.stop();
        preview = null;
        super.onFragmentDestroy();
    }

    private final class Preview extends LagramSettingsComponents.RealChatMessagesPreviewCell {
        final EditText input;
        final ChatMessageCell cell;
        final LinearLayout row;
        final Runnable play = this::send;
        final RectF rect = new RectF();
        FrameClock clock;
        SendFlight flight;
        Layout layout;
        float progress;
        int serial = 10;
        int attempts;
        float originX, originY;
        String lastText = "Hola";
        int style;

        Preview(Context context) {
            super(context, LagramSendActivity.this.getResourceProvider());
            setMode(MODE_BUBBLES_AND_GLASS);
            setOnClickListener(null);
            cell = outgoingCell();
            cell.setVisibility(INVISIBLE);
            row = new LinearLayout(context);
            row.setPadding(dp(12), dp(5), dp(12), 0);
            input = new EditText(context) {
                @Override protected void onDraw(Canvas c) {
                    rect.set(0,0,getWidth(),getHeight());
                    PearlV4.SHARED.drawChip(c,rect,Theme.isCurrentThemeDark(),1f);
                    if (flight != null && length() == 0) {
                        int old = getPaint().getColor();
                        getPaint().setColor(getCurrentHintTextColor());
                        getPaint().setAlpha(Math.round(255 * flight.hintAlpha(progress)));
                        c.drawText("Mensaje",getPaddingLeft(),getBaseline(),getPaint());
                        getPaint().setColor(old);
                    } else {
                        super.onDraw(c);
                    }
                }
            };
            input.setBackground(null);
            input.setTextSize(16);
            input.setTextColor(Theme.getColor(Theme.key_chat_messagePanelText));
            input.setHintTextColor(Theme.getColor(Theme.key_chat_messagePanelHint));
            input.setPadding(dp(15),0,dp(15),0);
            input.setSingleLine(true);
            input.setGravity(Gravity.CENTER_VERTICAL | Gravity.LEFT);
            input.setImeOptions(EditorInfo.IME_ACTION_SEND);
            input.setFilters(new InputFilter[]{new InputFilter.LengthFilter(24)});
            input.setText("Hola");
            input.setHint("Mensaje");
            input.setSelectAllOnFocus(true);
            input.setOnEditorActionListener((v,action,event) -> {
                if (action != EditorInfo.IME_ACTION_SEND) return false;
                send();
                return true;
            });
            row.addView(input,new LinearLayout.LayoutParams(0,dp(44),1));
            ImageButton send = new ImageButton(context);
            send.setContentDescription("Probar envío");
            send.setImageResource(R.drawable.send_plane_24);
            send.setColorFilter(Color.WHITE);
            send.setBackground(Theme.createRoundRectDrawable(dp(22),Theme.getColor(Theme.key_chat_messagePanelSend)));
            send.setOnClickListener(v -> send());
            LinearLayout.LayoutParams button = new LinearLayout.LayoutParams(dp(44),dp(44));
            button.leftMargin = dp(6);
            row.addView(send,button);
            addView(row, new LinearLayout.LayoutParams(-1,-2));
        }

        void stop() {
            removeCallbacks(play);
            removeCallbacks(begin);
            if (clock != null) clock.cancel();
            flight = null;
            input.invalidate();
        }

        void send() {
            stop();
            if (!isAttachedToWindow()) return;
            String text = input.getText().toString().trim();
            if (text.isEmpty()) {
                text = lastText;
                input.setText(text);
            }
            lastText = text;
            attempts = 0;
            style = sequence.take(SendFlight.choice());
            int account = getCurrentAccount();
            MessageObject msg = createMessage(account,UserConfig.getInstance(account).getClientUserId(),
                    ++serial,(int)(System.currentTimeMillis()/1000),text,true);
            cell.setVisibility(INVISIBLE);
            cell.setMessageObject(msg,null,false,false,false);
            requestLayout();
            postOnAnimation(begin);
        }

        final Runnable begin = this::beginFlight;
        void beginFlight() {
            if (!isAttachedToWindow()) return;
            if (isLayoutRequested() && isShown() && attempts++ < 3) {
                postOnAnimation(begin);
                return;
            }
            MessageObject msg = cell.getMessageObject();
            if (style == OFF || isLayoutRequested() || msg == null || msg.textLayoutBlocks == null || msg.textLayoutBlocks.size()!=1
                    || msg.getEmojiOnlyCount() > 0 || msg.textLayoutBlocks.get(0).textLayout.getLineCount()!=1) {
                if (input.getText().toString().trim().equals(lastText)) input.setText("");
                cell.setVisibility(VISIBLE);
                return;
            }
            cell.draw(new Canvas());
            layout = msg.textLayoutBlocks.get(0).textLayout;
            flight = new SendFlight(this,style,getResourceProvider(),layout);
            progress = 0;
            originX = row.getX()+input.getX()+input.getPaddingLeft()-input.getScrollX();
            originY = row.getY()+input.getY()+input.getBaseline()-layout.getLineBaseline(0);
            if (input.getText().toString().trim().equals(lastText)) input.setText("");
            input.setCursorVisible(false);
            clock = new FrameClock(duration(style),new FrameClock.Listener() {
                @Override public void onUpdate(float value) {
                    progress = value;
                    input.invalidate();
                    invalidate();
                }
                @Override public void onEnd(boolean cancelled) {
                    clock = null;
                    flight = null;
                    cell.setVisibility(VISIBLE);
                    input.setCursorVisible(true);
                    invalidate();
                }
            });
            clock.start();
        }

        @Override protected void dispatchDraw(Canvas canvas) {
            super.dispatchDraw(canvas);
            if (flight != null) {
                flight.draw(canvas,cell,layout,originX,originY,
                        cell.getX(),cell.getY()+cell.getPaddingTop(),progress);
            }
        }

        @Override protected void onDetachedFromWindow() {
            stop();
            super.onDetachedFromWindow();
        }
    }
}
