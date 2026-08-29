/*
 * This file is part of the L2ClientDat project.
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU
 * General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program. If not, see <http://www.gnu.org/licenses/>.
 */
package org.l2jmobius.actions;

/**
 * Lifecycle callbacks an {@link ActionTask} reports to whatever is driving it.<br>
 * Implemented by the Swing UI ({@code L2ClientDat}) and by the headless CLI runner alike, so
 * action classes do not depend on a visible window being present.
 */
public interface TaskHost
{
	void onStartTask();

	void onProgressTask(int val);

	void onStopTask();

	void onAbortTask();
}
