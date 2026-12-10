package com.newtube.mobile.ui.playback;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import com.liskovsoft.mediaserviceinterfaces.data.CommentItem;

import org.junit.Test;

/** #190: a comment author's avatar opens the channel named by their @handle. */
public class CommentAuthorChannelTest {
    @Test
    public void aHandleIsTheChannelToOpen() {
        assertEquals("@MrBeast", CommentsAdapter.authorChannelId(comment("@MrBeast")));
        assertEquals("@some.one-99", CommentsAdapter.authorChannelId(comment(" @some.one-99 ")));
    }

    @Test
    public void aDisplayNameOrNothingOpensNothing() {
        assertNull(CommentsAdapter.authorChannelId(comment("Mr Beast")));
        assertNull(CommentsAdapter.authorChannelId(comment("@two words")));
        assertNull(CommentsAdapter.authorChannelId(comment("@")));
        assertNull(CommentsAdapter.authorChannelId(comment("@a/b")));
        assertNull(CommentsAdapter.authorChannelId(comment(null)));
        assertNull(CommentsAdapter.authorChannelId(null));
    }

    private static CommentItem comment(String author) {
        return new CommentItem() {
            @Override public String getId() { return "c"; }
            @Override public String getMessage() { return "m"; }
            @Override public String getAuthorName() { return author; }
            @Override public String getAuthorPhoto() { return null; }
            @Override public String getPublishedDate() { return null; }
            @Override public String getNestedCommentsKey() { return null; }
            @Override public boolean isLiked() { return false; }
            @Override public String getLikeCount() { return null; }
            @Override public String getReplyCount() { return null; }
            @Override public boolean isEmpty() { return false; }
        };
    }
}
