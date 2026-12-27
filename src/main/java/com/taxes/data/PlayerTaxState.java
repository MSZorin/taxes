package com.taxes.data;

import java.util.ArrayList;
import java.util.List;

// per player state saved to state.json.
public final class PlayerTaxState {
	public String name = "";
	public long debt;
	public long nextTaxDay = -1L;

	public boolean deferredActive;
	public long deferredDueTime;
	public long deferredPenalty;
	public boolean deferredNoticeDue;

	public long pendingNoticeId;
	public boolean pendingDeferred;
	public long pendingTotalDue;
	public String pendingNoticeJson = "";

	public boolean evading;
	public String irsWitherUuid = "";
	public int evasionCount;

	public long totalAssessed;
	public long totalPaid;
	public long totalDeferred;
	public int noticesOpened;

	public List<LinkedChest> linkedChests = new ArrayList<>();

	public PlayerTaxState() {
	}

	// repairs null fields from old state files.
	public void sanitize() {
		if (name == null) {
			name = "";
		}
		if (pendingNoticeJson == null) {
			pendingNoticeJson = "";
		}
		if (irsWitherUuid == null) {
			irsWitherUuid = "";
		}
		if (linkedChests == null) {
			linkedChests = new ArrayList<>();
		}
		linkedChests.removeIf(link -> link == null || link.dimension == null);
	}

	public static final class LinkedChest {
		public String dimension;
		public int x;
		public int y;
		public int z;

		public LinkedChest() {
		}

		public LinkedChest(String dimension, int x, int y, int z) {
			this.dimension = dimension;
			this.x = x;
			this.y = y;
			this.z = z;
		}

		public boolean matches(String dimension, int x, int y, int z) {
			return this.x == x && this.y == y && this.z == z && this.dimension != null && this.dimension.equals(dimension);
		}
	}
}
